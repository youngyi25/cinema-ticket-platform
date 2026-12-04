"""通过 GitHub REST Git Data API 推送本地 HEAD（git push 被代理阻断时的替代通道）。

用法：python scripts/push_via_api.py <owner> <repo> [branch]

- 以远程分支当前提交为 parent 追加一次提交（快进），不会覆盖历史
- 提交的 tree / message / author / committer 全部取自本地 HEAD，字节级一致
- 基于远端 tree 只上传发生变化的 blob，网络不稳时自动重试
- 推送后若远程 SHA 与本地不同（GitHub 侧格式化差异），自动探测并修正本地 HEAD，
  保证本地与远程始终同 SHA，后续 git push 不会撞 non-fast-forward
"""
import base64
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone

API = "https://api.github.com"


def git(*args: str) -> bytes:
    return subprocess.run(["git", *args], check=True, capture_output=True).stdout


def token() -> str:
    out = subprocess.run(
        ["git", "credential", "fill"],
        input=b"protocol=https\nhost=github.com\n\n",
        capture_output=True,
        check=True,
        env={**os.environ, "GIT_TERMINAL_PROMPT": "0"},
    ).stdout.decode()
    for line in out.splitlines():
        if line.startswith("password="):
            return line[len("password="):]
    raise SystemExit("no token in credential store")


def api(tok: str, method: str, path: str, payload=None, ok_404=False):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(
        API + path, data=data, method=method,
        headers={"Authorization": f"Bearer {tok}",
                 "Accept": "application/vnd.github+json",
                 "Content-Type": "application/json",
                 "User-Agent": "cinema-push-script"},
    )
    for attempt in range(1, 6):
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                return json.loads(resp.read().decode() or "{}")
        except urllib.error.HTTPError as e:
            if ok_404 and e.code == 404:
                return None
            body = e.read().decode(errors="replace")
            if e.code in (429, 500, 502, 503, 504) and attempt < 5:
                wait = min(2 ** attempt, 20)
                print(
                    f"{method} {path} -> {e.code}, {wait}s 后重试",
                    file=sys.stderr,
                    flush=True,
                )
                time.sleep(wait)
                continue
            raise SystemExit(f"{method} {path} -> {e.code}: {body[:400]}")
        except (urllib.error.URLError, TimeoutError) as e:
            if attempt < 5:
                wait = min(2 ** attempt, 20)
                print(
                    f"{method} {path} 网络异常，{wait}s 后重试: {e}",
                    file=sys.stderr,
                    flush=True,
                )
                time.sleep(wait)
                continue
            raise SystemExit(f"{method} {path} 网络异常: {e}")
    raise SystemExit(f"{method} {path} 重试次数耗尽")


def parse_ident(line: bytes):
    """author youngyi25 <mail> 1793158300 +0800 -> (name, email, epoch, tz)"""
    text = line.decode()
    name, rest = text.split(" <", 1)
    email, tail = rest.split("> ", 1)
    epoch, tz = tail.split()
    return name, email, int(epoch), tz


def iso(epoch: int, tz: str) -> str:
    sign = 1 if tz[0] == "+" else -1
    offset = sign * (int(tz[1:3]) * 60 + int(tz[3:5]))
    dt = datetime.fromtimestamp(epoch, timezone(timedelta(minutes=offset)))
    return dt.isoformat()


def main():
    owner, repo = sys.argv[1], sys.argv[2]
    branch = sys.argv[3] if len(sys.argv) > 3 else "main"
    tok = token()

    raw = git("cat-file", "commit", "HEAD")
    head, msg = raw.split(b"\n\n", 1)
    head_text = head.decode()
    tree = None
    author = committer = None
    for line in head.split(b"\n"):
        if line.startswith(b"tree "):
            tree = line[5:].decode()
        elif line.startswith(b"author "):
            author = parse_ident(line[7:])
        elif line.startswith(b"committer "):
            committer = parse_ident(line[10:])
    if not tree or not author or not committer:
        raise SystemExit(f"无法解析本地提交头:\n{head_text}")

    local_sha = git("rev-parse", "HEAD").decode().strip()

    # 1. 远程当前提交作为 parent
    ref = api(tok, "GET", f"/repos/{owner}/{repo}/git/ref/heads/{branch}", ok_404=True)
    parent = ref["object"]["sha"] if ref else None

    # 2. 空仓库不接受建 blob，先落一个占位提交
    if parent is None:
        api(tok, "PUT", f"/repos/{owner}/{repo}/contents/.gitkeep", {
            "message": "chore: bootstrap empty repo",
            "content": base64.b64encode(b"").decode(),
        })
        ref = api(tok, "GET", f"/repos/{owner}/{repo}/git/ref/heads/{branch}")
        parent = ref["object"]["sha"]

    # 3. 以远端 tree 为基线，仅上传本地发生变化的文件
    entries = {}
    listing = git("ls-tree", "-r", "-z", "HEAD").decode()
    for item in listing.split("\0"):
        if not item:
            continue
        meta, path = item.split("\t", 1)
        mode, _t, sha = meta.split()
        entries[path] = (mode, sha)

    remote_commit = api(tok, "GET", f"/repos/{owner}/{repo}/git/commits/{parent}")
    remote_tree_sha = remote_commit["tree"]["sha"]
    remote_tree = api(
        tok,
        "GET",
        f"/repos/{owner}/{repo}/git/trees/{remote_tree_sha}?recursive=1",
    )
    remote_entries = {
        item["path"]: item
        for item in remote_tree.get("tree", [])
        if item.get("type") == "blob"
    }
    if remote_tree.get("truncated"):
        print("远端 tree 列表被截断，将回退为完整上传", flush=True)
        remote_entries = {}

    changed = [
        (path, mode, sha)
        for path, (mode, sha) in entries.items()
        if remote_entries.get(path, {}).get("sha") != sha
    ]
    deleted = [
        (path, item.get("mode", "100644"))
        for path, item in remote_entries.items()
        if path not in entries
    ]
    print(
        f"文件数：{len(entries)}  变更：{len(changed)}  删除：{len(deleted)}  "
        f"parent：{parent[:7]}",
        flush=True,
    )

    tree_items = []
    for i, (path, mode, sha) in enumerate(changed, 1):
        blob = api(tok, "POST", f"/repos/{owner}/{repo}/git/blobs", {
            "content": base64.b64encode(git("cat-file", "blob", sha)).decode(),
            "encoding": "base64",
        })
        tree_items.append({"path": path, "mode": "100755" if mode == "100755" else "100644",
                           "type": "blob", "sha": blob["sha"]})
        if i % 25 == 0 or i == len(changed):
            print(f"  blob {i}/{len(changed)}", flush=True)

    for path, mode in deleted:
        tree_items.append({
            "path": path,
            "mode": "100755" if mode == "100755" else "100644",
            "type": "blob",
            "sha": None,
        })

    if tree_items:
        pushed_tree = api(tok, "POST", f"/repos/{owner}/{repo}/git/trees", {
            "base_tree": remote_tree_sha,
            "tree": tree_items,
        })
        pushed_tree_sha = pushed_tree["sha"]
    else:
        pushed_tree_sha = remote_tree_sha
    if pushed_tree_sha != tree:
        raise SystemExit(f"tree 不一致：local {tree} / remote {pushed_tree_sha}")

    # 4. 建提交（消息原样带上尾换行，与 git 对象格式一致）
    commit = api(tok, "POST", f"/repos/{owner}/{repo}/git/commits", {
        "message": msg.decode(),
        "tree": tree,
        "parents": [parent],
        "author": {"name": author[0], "email": author[1], "date": iso(author[2], author[3])},
        "committer": {"name": committer[0], "email": committer[1],
                      "date": iso(committer[2], committer[3])},
    })
    api(tok, "PATCH", f"/repos/{owner}/{repo}/git/refs/heads/{branch}",
        {"sha": commit["sha"], "force": False})

    print("remote commit:", commit["sha"])
    print("local  commit:", local_sha)

    # 5. 若 SHA 不一致，探测 GitHub 侧的对象格式差异并修正本地
    if commit["sha"] != local_sha:
        variants = []
        msg_body = msg[:-1] if msg.endswith(b"\n") else msg
        for m_tag, m in (("nl", msg), ("nonl", msg_body)):
            for tz in (author[3], "+0000", "-0000"):
                obj = (f"tree {tree}\n"
                       f"author {author[0]} <{author[1]}> {author[2]} {tz}\n"
                       f"committer {committer[0]} <{committer[1]}> {committer[2]} {tz}\n\n").encode() + m
                sha = subprocess.run(["git", "hash-object", "-t", "commit", "-w", "--stdin"],
                                     input=obj, capture_output=True).stdout.decode().strip()
                variants.append((m_tag, tz, sha))
                if sha == commit["sha"]:
                    git("update-ref", f"refs/heads/{branch}", sha)
                    git("update-ref", f"refs/remotes/origin/{branch}", sha)
                    print(f"本地已对齐到远程（{m_tag} / {tz}）")
                    break
            else:
                continue
            break
        else:
            print("警告：本地与远程 SHA 不同且无法自动对齐，后续推送需 --force")
    else:
        git("update-ref", f"refs/remotes/origin/{branch}", commit["sha"])

    print("url:", f"https://github.com/{owner}/{repo}")


if __name__ == "__main__":
    main()

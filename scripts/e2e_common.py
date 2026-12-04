#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""Shared HTTP Session helpers for the local end-to-end scripts."""

import json
import os
import sys
import urllib.error
import urllib.request
import uuid
from http.cookiejar import CookieJar


class ApiClient:
    def __init__(self, base_url, cookie_header=None, timeout=30):
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.cookie_header = cookie_header
        self.cookie_jar = CookieJar() if cookie_header is None else None
        handlers = [urllib.request.ProxyHandler({})]
        if self.cookie_jar is not None:
            handlers.append(urllib.request.HTTPCookieProcessor(self.cookie_jar))
        self.opener = urllib.request.build_opener(*handlers)

    def call(self, method, path, body=None):
        data = None
        headers = {"Content-Type": "application/json"}
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        if self.cookie_header:
            headers["Cookie"] = self.cookie_header
        request = urllib.request.Request(
            self.base_url + path, data=data, headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=self.timeout) as response:
                return self._decode(response.read())
        except urllib.error.HTTPError as exc:
            return self._decode(exc.read(), fallback_code=exc.code)
        except urllib.error.URLError as exc:
            return {"code": -1, "msg": "请求失败: %s" % exc.reason}

    def session_cookie(self):
        if self.cookie_header:
            return self.cookie_header
        if self.cookie_jar is None:
            return ""
        return "; ".join("%s=%s" % (cookie.name, cookie.value)
                         for cookie in self.cookie_jar)

    @staticmethod
    def _decode(raw, fallback_code=-1):
        text = raw.decode("utf-8", errors="replace")
        try:
            return json.loads(text)
        except json.JSONDecodeError:
            return {"code": fallback_code, "msg": text or "响应不是合法 JSON"}


def required_env(name):
    value = os.environ.get(name, "").strip()
    if not value:
        raise RuntimeError("缺少环境变量 %s" % name)
    return value


def login_from_env(client, prefix):
    username = required_env("%s_USERNAME" % prefix)
    password = required_env("%s_PASSWORD" % prefix)
    response = client.call("POST", "/api/auth/login", {
        "username": username,
        "password": password
    })
    if response.get("code") != 0:
        raise RuntimeError("%s 登录失败: %s" % (prefix, response.get("msg", response)))
    return client.call("GET", "/api/auth/me")


def resolve_credentials(prefix):
    try:
        return required_env("%s_USERNAME" % prefix), required_env("%s_PASSWORD" % prefix)
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        print("请通过环境变量提供本地测试账号，不要把账号密码写入脚本。", file=sys.stderr)
        raise SystemExit(2)


def create_ephemeral_user(admin_client, base_url, nickname="端到端测试用户"):
    suffix = uuid.uuid4().hex[:8]
    username = "e2e_" + suffix
    password = "E2e!" + uuid.uuid4().hex[:12]
    phone = "139" + str(uuid.uuid4().int)[-8:]
    response = admin_client.call("POST", "/member", {
        "username": username,
        "password": password,
        "phone": phone,
        "nickname": nickname
    })
    if response.get("code") != 0:
        raise RuntimeError("创建临时测试会员失败: %s" % response.get("msg", response))
    client = ApiClient(base_url)
    login = client.call("POST", "/api/auth/login", {
        "username": username,
        "password": password
    })
    if login.get("code") != 0:
        raise RuntimeError("临时测试会员登录失败: %s" % login.get("msg", login))
    return client

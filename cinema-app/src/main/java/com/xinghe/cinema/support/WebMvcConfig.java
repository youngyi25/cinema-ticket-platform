package com.xinghe.cinema.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final String posterLocation;

    public WebMvcConfig(AuthInterceptor authInterceptor,
                        @Value("${cinema.upload.poster-dir:./data/uploads/posters}") String posterDir) {
        this.authInterceptor = authInterceptor;
        String location = Path.of(posterDir).toAbsolutePath().normalize().toUri().toString();
        this.posterLocation = location.endsWith("/") ? location : location + "/";
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**", "/order/**", "/payment/**", "/ticket/**",
                        "/member/**", "/movie/**", "/cinema/**", "/session/**", "/price/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/media/posters/**")
                .addResourceLocations(posterLocation)
                .setCachePeriod(3600);
    }
}

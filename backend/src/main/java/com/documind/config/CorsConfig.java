package com.documind.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;


@Configuration
public class CorsConfig {


    @Bean
    public CorsConfigurationSource corsConfigurationSource() {


        CorsConfiguration configuration = new CorsConfiguration();


        // Allow your deployed React frontend
        configuration.setAllowedOrigins(
            List.of("https://documind-frontend-eawc.onrender.com/")
        );


        // Allowed HTTP methods
        configuration.setAllowedMethods(
            List.of(
                "GET",
                "POST",
                "PUT",
                "PATCH",
                "DELETE",
                "OPTIONS"
            )
        );


        // Allow JWT Authorization header
        configuration.setAllowedHeaders(
            List.of(
                "Authorization",
                "Content-Type",
                "Accept"
            )
        );


        // JWT is sent through Authorization header, not cookies
        configuration.setAllowCredentials(false);


        // Cache preflight response for one hour
        configuration.setMaxAge(3600L);


        UrlBasedCorsConfigurationSource source =
            new UrlBasedCorsConfigurationSource();


        // Apply CORS to all API endpoints
        source.registerCorsConfiguration("/**", configuration);


        return source;
    }
}

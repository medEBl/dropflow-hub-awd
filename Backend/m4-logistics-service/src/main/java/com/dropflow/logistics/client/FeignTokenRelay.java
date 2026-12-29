package com.dropflow.logistics.client;

import com.dropflow.logistics.security.CurrentUser;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/** Transmet à M3 le token Keycloak de l'appelant : M3 applique ses propres règles de rôles. */
@Component
public class FeignTokenRelay implements RequestInterceptor {

    private final CurrentUser currentUser;

    public FeignTokenRelay(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    @Override
    public void apply(RequestTemplate template) {
        String token = currentUser.accessToken();
        if (token != null) {
            template.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
    }
}

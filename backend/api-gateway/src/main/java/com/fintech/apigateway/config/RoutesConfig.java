package com.fintech.apigateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import com.fintech.apigateway.security.IdentityRelay;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.setPath;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.stripPrefix;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;

@Configuration
public class RoutesConfig {

    private String serviceToken = "";

    @Bean
    RouterFunction<ServerResponse> gatewayRoutes(
            @Value("${app.routes.auth-url}") String auth,
            @Value("${app.routes.customer-url}") String customer,
            @Value("${app.routes.transaction-url}") String transaction,
            @Value("${app.routes.risk-url}") String risk,
            @Value("${app.routes.audit-url}") String audit,
            @Value("${app.routes.ml-url}") String ml,
            @Value("${app.security.internal-token:}") String serviceToken) {

        this.serviceToken = serviceToken;
        return api("auth-service", auth, "/api/v1/auth/**")
                .and(api("customer-service", customer, "/api/v1/customers/**", "/api/v1/accounts/**"))
                .and(api("transaction-service", transaction, "/api/v1/transactions/**"))
                .and(api("risk-service", risk, "/api/v1/risk/**"))
                .and(api("audit-service", audit, "/api/v1/audit/**"))
                // Lecture du modèle (version, rapport, projections) : /api/v1/ml/model/info -> ml-service /model/info
                .and(route("ml-service")
                        .route(path("/api/v1/ml/**"), http())
                        .before(uri(ml))
                        .before(stripPrefix(3))
                        .before(IdentityRelay.relay(serviceToken))
                        .build())
                // Documentation Swagger de chaque service, servie via le Gateway
                .and(docs("auth", auth))
                .and(docs("customer", customer))
                .and(docs("transaction", transaction))
                .and(docs("risk", risk))
                .and(docs("audit", audit));
    }

    private RouterFunction<ServerResponse> api(String id, String url, String... patterns) {
        return route(id)
                .route(path(patterns), http())
                .before(uri(url))
                .before(IdentityRelay.relay(serviceToken))
                .build();
    }

    private RouterFunction<ServerResponse> docs(String name, String url) {
        return route(name + "-docs")
                .route(path("/docs/" + name + "/v3/api-docs"), http())
                .before(uri(url))
                .before(setPath("/v3/api-docs"))
                .build();
    }
}
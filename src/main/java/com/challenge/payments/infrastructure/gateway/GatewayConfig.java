package com.challenge.payments.infrastructure.gateway;

import com.challenge.payments.domain.port.BankNetwork;
import com.challenge.payments.domain.port.CardNetwork;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayProperties.class)
class GatewayConfig {

    @Bean
    CardNetwork cardNetwork(GatewayProperties properties) {
        return new HttpCardNetwork(properties.cardNetwork(), properties.resilience());
    }

    @Bean
    BankNetwork bankNetwork(GatewayProperties properties) {
        return new HttpBankNetwork(properties.bankNetwork(), properties.resilience());
    }
}

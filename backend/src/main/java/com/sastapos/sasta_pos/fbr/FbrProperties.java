package com.sastapos.sasta_pos.fbr;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "fbr")
@Getter
@Setter
public class FbrProperties {

    private Api api = new Api();
    private Vault vault = new Vault();
    private Outbox outbox = new Outbox();

    @Getter
    @Setter
    public static class Api {
        private String baseUrl = "https://gw.fbr.gov.pk";
        private String sandboxSubmitPath = "/di_data/v1/di/postinvoicedata_sb";
        private String productionSubmitPath = "/di_data/v1/di/postinvoicedata";
        private String sandboxValidatePath = "/di_data/v1/di/validateinvoicedata_sb";
        private String productionValidatePath = "/di_data/v1/di/validateinvoicedata";
        private int requestTimeoutMs = 10000;
    }

    @Getter
    @Setter
    public static class Vault {
        private String masterKey = "sasta-pos-default-fbr-vault-master-key-2026-32";
    }

    @Getter
    @Setter
    public static class Outbox {
        private boolean enabled = true;
        private long pollIntervalMs = 5000;
        private int batchSize = 10;
    }

}


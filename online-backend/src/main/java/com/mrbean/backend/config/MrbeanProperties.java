package com.mrbean.backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MRBEAN server settings (application.yml prefix "mrbean", normally from environment variables).
 */
@Data
@ConfigurationProperties(prefix = "mrbean")
public class MrbeanProperties {

    /**
     * Folder with the engine key pairs (issuer, recipient, ingest; *-private.der / *-public.der),
     * the same files tools/LabAuthorityTool.java creates. Never inside the repository.
     */
    private String keysDir = "";

    /**
     * App-wide upload token sent by phones as X-MRBEAN-Lab-Token. Empty = no token required.
     */
    private String uploadToken = "";

    /**
     * Base URL phones use for automatic upload, e.g. http://192.168.1.20:8080/mrbean.
     * Returned to the app at login so it can call MeshApi.configureServer.
     */
    private String publicUrl = "";

    /**
     * Optional first ADMIN account, created at startup when no user with this email exists.
     */
    private BootstrapAdmin bootstrapAdmin = new BootstrapAdmin();

    @Data
    public static class BootstrapAdmin {
        private String fullName = "MRBEAN Administrator";
        private String email = "";
        private String phoneNumber = "";
        private String password = "";
    }
}

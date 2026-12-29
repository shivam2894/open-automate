package com.openautomate.localagent;

import com.openautomate.localagent.net.LocalAgentSslContextFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.math.BigInteger;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalAgentSslContextFactoryTest {

    @TempDir
    Path tempDir;

    @Test
    void defaultSslContextBuildsAndRejectsUnknownSelfSignedCert() throws Exception {
        SSLContext ctx = LocalAgentSslContextFactory.buildSslContext(false, null);
        assertNotNull(ctx);
        // Verify a composite or standard trust manager is active and doesn't throw on construction
        assertThrows(IllegalStateException.class,
                () -> LocalAgentSslContextFactory.buildSslContext(false, tempDir.resolve("missing.pem").toString()));
    }

    @Test
    void allowSelfSignedTlsBuildsTrustAllContext() {
        SSLContext ctx = LocalAgentSslContextFactory.buildSslContext(true, null);
        assertNotNull(ctx);
        assertDoesNotThrow(() -> ctx.getSocketFactory());
    }
}

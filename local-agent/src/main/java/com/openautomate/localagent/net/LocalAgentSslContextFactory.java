package com.openautomate.localagent.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.InputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Builds an {@link SSLContext} for Control Plane HTTPS communication that trusts:
 * <ol>
 *   <li>The JVM default {@code cacerts} truststore</li>
 *   <li>OS-native truststores (macOS {@code KeychainStore}, Windows {@code Windows-ROOT}/{@code Windows-MY},
 *       and standard Linux system CA bundles)</li>
 *   <li>An optional user-configured custom CA certificate PEM file</li>
 * </ol>
 * Optionally, when {@code allowSelfSignedTls} is explicitly enabled by the user for internal/dev
 * deployments, self-signed server certificates are accepted.
 */
public final class LocalAgentSslContextFactory {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentSslContextFactory.class);

    private static final List<String> LINUX_CA_BUNDLES = List.of(
            "/etc/ssl/certs/ca-certificates.crt",
            "/etc/pki/tls/certs/ca-bundle.crt",
            "/etc/ssl/cert.pem"
    );

    private LocalAgentSslContextFactory() {
    }

    public static SSLContext buildSslContext(boolean allowSelfSignedTls, String customCaCertPath) {
        try {
            if (allowSelfSignedTls) {
                log.warn("Control Plane TLS certificate verification is bypassed because allowSelfSignedTls=true.");
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[]{new TrustAllExtendedTrustManager()}, new SecureRandom());
                return ctx;
            }

            List<X509TrustManager> delegates = new ArrayList<>();
            addTrustManagersFromKeyStore(delegates, null, "JVM default cacerts");

            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("mac")) {
                loadNativeKeyStore(delegates, "KeychainStore");
            } else if (os.contains("win")) {
                loadNativeKeyStore(delegates, "Windows-ROOT");
                loadNativeKeyStore(delegates, "Windows-MY");
            } else if (os.contains("linux")) {
                for (String bundle : LINUX_CA_BUNDLES) {
                    Path bundlePath = Paths.get(bundle);
                    if (Files.isRegularFile(bundlePath) && Files.isReadable(bundlePath)) {
                        loadPemTrustStore(delegates, bundlePath, "Linux CA bundle " + bundle, false);
                    }
                }
            }

            if (customCaCertPath != null && !customCaCertPath.isBlank()) {
                Path customPath = Paths.get(customCaCertPath.trim()).toAbsolutePath().normalize();
                loadPemTrustStore(delegates, customPath, "custom CA certificate " + customPath, true);
            }

            if (delegates.isEmpty()) {
                return SSLContext.getDefault();
            }

            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new CompositeX509ExtendedTrustManager(delegates)}, new SecureRandom());
            return ctx;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize Control Plane SSLContext: " + e.getMessage(), e);
        }
    }

    private static void loadNativeKeyStore(List<X509TrustManager> delegates, String storeType) {
        try {
            KeyStore ks = KeyStore.getInstance(storeType);
            ks.load(null, null);
            addTrustManagersFromKeyStore(delegates, ks, "OS truststore " + storeType);
        } catch (Exception e) {
            log.debug("Could not load OS truststore {}: {}", storeType, e.getMessage());
        }
    }

    private static void loadPemTrustStore(
            List<X509TrustManager> delegates,
            Path pemPath,
            String description,
            boolean required) {
        if (!Files.isRegularFile(pemPath) || !Files.isReadable(pemPath)) {
            if (required) {
                throw new IllegalStateException("Custom CA certificate file not found or unreadable: " + pemPath);
            }
            return;
        }
        try (InputStream in = Files.newInputStream(pemPath)) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            Collection<? extends Certificate> certs = cf.generateCertificates(in);
            if (certs == null || certs.isEmpty()) {
                if (required) {
                    throw new IllegalStateException("No X.509 certificates found in " + pemPath);
                }
                return;
            }
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            int idx = 0;
            for (Certificate cert : certs) {
                ks.setCertificateEntry("cert-" + (++idx), cert);
            }
            addTrustManagersFromKeyStore(delegates, ks, description);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            if (required) {
                throw new IllegalStateException("Failed to load " + description + ": " + e.getMessage(), e);
            }
            log.debug("Could not load {}: {}", description, e.getMessage());
        }
    }

    private static void addTrustManagersFromKeyStore(
            List<X509TrustManager> delegates,
            KeyStore keyStore,
            String description) throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(keyStore);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager x509) {
                delegates.add(x509);
                log.debug("Loaded X509TrustManager from {}", description);
            }
        }
    }

    static final class CompositeX509ExtendedTrustManager extends X509ExtendedTrustManager {
        private final List<X509TrustManager> delegates;

        CompositeX509ExtendedTrustManager(List<X509TrustManager> delegates) {
            this.delegates = List.copyOf(delegates);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            tryAll(tm -> tm.checkClientTrusted(chain, authType));
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            tryAll(tm -> tm.checkServerTrusted(chain, authType));
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            tryAll(tm -> {
                if (tm instanceof X509ExtendedTrustManager ext) {
                    ext.checkClientTrusted(chain, authType, socket);
                } else {
                    tm.checkClientTrusted(chain, authType);
                }
            });
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            tryAll(tm -> {
                if (tm instanceof X509ExtendedTrustManager ext) {
                    ext.checkServerTrusted(chain, authType, socket);
                } else {
                    tm.checkServerTrusted(chain, authType);
                }
            });
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            tryAll(tm -> {
                if (tm instanceof X509ExtendedTrustManager ext) {
                    ext.checkClientTrusted(chain, authType, engine);
                } else {
                    tm.checkClientTrusted(chain, authType);
                }
            });
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            tryAll(tm -> {
                if (tm instanceof X509ExtendedTrustManager ext) {
                    ext.checkServerTrusted(chain, authType, engine);
                } else {
                    tm.checkServerTrusted(chain, authType);
                }
            });
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> issuers = new ArrayList<>();
            for (X509TrustManager tm : delegates) {
                X509Certificate[] tmIssuers = tm.getAcceptedIssuers();
                if (tmIssuers != null) {
                    issuers.addAll(Arrays.asList(tmIssuers));
                }
            }
            return issuers.toArray(new X509Certificate[0]);
        }

        private void tryAll(TrustCheck check) throws CertificateException {
            CertificateException firstFailure = null;
            for (X509TrustManager tm : delegates) {
                try {
                    check.verify(tm);
                    return;
                } catch (CertificateException ex) {
                    if (firstFailure == null) {
                        firstFailure = ex;
                    } else {
                        firstFailure.addSuppressed(ex);
                    }
                }
            }
            if (firstFailure != null) {
                throw firstFailure;
            }
            throw new CertificateException("No trust managers configured");
        }

        @FunctionalInterface
        private interface TrustCheck {
            void verify(X509TrustManager tm) throws CertificateException;
        }
    }

    private static final class TrustAllExtendedTrustManager extends X509ExtendedTrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) {
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) {
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}

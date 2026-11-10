package com.openautomate.config;

import org.apache.catalina.valves.RemoteIpValve;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.ApplicationContextException;
import org.springframework.context.annotation.Configuration;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.regex.Pattern;

/**
 * Enterprise Tomcat Trusted Proxy Configuration Customizer.
 * Enforces strict literal IP/CIDR validation for Nginx reverse proxy integration,
 * configuring Tomcat's RemoteIpValve strictly before embedded connector initializes.
 */
@Configuration
@ConditionalOnClass(TomcatServletWebServerFactory.class)
public class TomcatTrustedProxyConfiguration implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

    private static final Logger log = LoggerFactory.getLogger(TomcatTrustedProxyConfiguration.class);
    private static final Pattern IPV4_PATTERN = Pattern.compile("^((25[0-5]|(2[0-4]|1\\d|[1-9]|)\\d)\\.){3}(25[0-5]|(2[0-4]|1\\d|[1-9]|)\\d)$");
    private static final Pattern IPV6_PATTERN = Pattern.compile("^[0-9a-fA-F:]+$");

    @Value("${openautomate.security.trusted-proxy-ip:#{null}}")
    private String trustedProxyIp;

    @Value("${openautomate.security.trusted-proxy-cidr:#{null}}")
    private String trustedProxyCidr;

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        String anchoredRegex;

        if (trustedProxyCidr != null && !trustedProxyCidr.trim().isEmpty()) {
            anchoredRegex = configureFromCidr(trustedProxyCidr.trim());
        } else {
            anchoredRegex = configureFromExactIp(trustedProxyIp);
        }

        factory.addContextCustomizers(context -> {
            RemoteIpValve valve = new RemoteIpValve();
            valve.setRemoteIpHeader("X-Forwarded-For");
            valve.setProtocolHeader("X-Forwarded-Proto");
            valve.setInternalProxies(anchoredRegex);
            context.getPipeline().addValve(valve);
        });

        log.info("Successfully configured secure Tomcat RemoteIpValve with anchored internalProxies regex: {}", anchoredRegex);
    }

    private String configureFromExactIp(String rawIpProperty) {
        if (rawIpProperty == null || rawIpProperty.trim().isEmpty()) {
            throw new ApplicationContextException(
                    "FATAL: openautomate.security.trusted-proxy-ip (OPENAUTOMATE_TRUSTED_PROXY_IP) " +
                    "is missing or empty. Application startup aborted to prevent unauthenticated header spoofing."
            );
        }

        String rawIp = rawIpProperty.trim();

        if (rawIp.contains("/") || rawIp.contains("*") || rawIp.contains("?") || rawIp.contains(" ")) {
            throw new ApplicationContextException(
                    "FATAL: openautomate.security.trusted-proxy-ip must be a literal IPv4 or IPv6 address, " +
                    "not a CIDR, hostname, or wildcard pattern: " + rawIp
            );
        }

        InetAddress validatedAddress;
        try {
            validatedAddress = parseLiteralIp(rawIp);
        } catch (IllegalArgumentException ex) {
            throw new ApplicationContextException(
                    "FATAL: openautomate.security.trusted-proxy-ip is not a syntactically valid literal IPv4/IPv6 address: " + rawIp, ex
            );
        }

        if (validatedAddress instanceof Inet4Address) {
            return "^" + Pattern.quote(rawIp) + "$";
        } else {
            return "^" + Pattern.quote(validatedAddress.getHostAddress()) + "$";
        }
    }

    private String configureFromCidr(String cidr) {
        String[] parts = cidr.split("/");
        if (parts.length != 2) {
            throw new ApplicationContextException("FATAL: Invalid CIDR format for openautomate.security.trusted-proxy-cidr: " + cidr);
        }

        String ipPart = parts[0].trim();
        int prefixLength;
        try {
            prefixLength = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            throw new ApplicationContextException("FATAL: Invalid CIDR prefix length: " + parts[1]);
        }

        if (prefixLength < 28 || prefixLength > 30) {
            throw new ApplicationContextException(
                    "FATAL: openautomate.security.trusted-proxy-cidr prefix length must be between /28 and /30: " + cidr
            );
        }

        InetAddress baseAddress;
        try {
            baseAddress = parseLiteralIp(ipPart);
        } catch (IllegalArgumentException ex) {
            throw new ApplicationContextException("FATAL: Invalid base IP in CIDR: " + ipPart, ex);
        }

        if (!(baseAddress instanceof Inet4Address)) {
            throw new ApplicationContextException("FATAL: Only IPv4 CIDRs are currently supported for trusted-proxy-cidr: " + cidr);
        }

        byte[] bytes = baseAddress.getAddress();
        int ipInt = ((bytes[0] & 0xFF) << 24) | ((bytes[1] & 0xFF) << 16) | ((bytes[2] & 0xFF) << 8) | (bytes[3] & 0xFF);
        int mask = ~((1 << (32 - prefixLength)) - 1);
        int network = ipInt & mask;
        int broadcast = network | ~mask;

        StringBuilder regex = new StringBuilder("^(");
        for (int i = network; i <= broadcast; i++) {
            if (i > network) {
                regex.append("|");
            }
            String ipStr = String.format("%d.%d.%d.%d",
                    (i >>> 24) & 0xFF,
                    (i >>> 16) & 0xFF,
                    (i >>> 8) & 0xFF,
                    i & 0xFF);
            regex.append(Pattern.quote(ipStr));
        }
        regex.append(")$");
        return regex.toString();
    }

    private static InetAddress parseLiteralIp(String rawIp) {
        if (!IPV4_PATTERN.matcher(rawIp).matches() && !IPV6_PATTERN.matcher(rawIp).matches()) {
            throw new IllegalArgumentException("Not a literal IPv4 or IPv6 address: " + rawIp);
        }
        try {
            return InetAddress.getByName(rawIp);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid literal IP: " + rawIp, ex);
        }
    }
}

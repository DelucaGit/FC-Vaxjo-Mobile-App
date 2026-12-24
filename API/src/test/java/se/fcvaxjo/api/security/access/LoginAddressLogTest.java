package se.fcvaxjo.api.security.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;

import se.fcvaxjo.api.security.LoginAddressLog;
import se.fcvaxjo.api.security.LoginAttemptLimiter;

/**
 * TEMPORARY (issue #311): remove together with {@link LoginAddressLog} in #159.
 *
 * Uses a real Tomcat with the prod settings for the client IP, like {@link LoginClientIpServerTest}.
 * Only failed logins for an email without an account are sent, so nothing is written to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.forward-headers-strategy=native",
        "server.tomcat.remoteip.remote-ip-header=X-Real-IP",
        "server.tomcat.remoteip.protocol-header=X-Forwarded-Proto" })
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class LoginAddressLogTest {

    private static final String EMAIL = "address-log-no-account@example.test";

    @LocalServerPort
    private int port;

    @Autowired
    private LoginAttemptLimiter limiter;

    @BeforeEach
    @AfterEach
    void clearCounters() {
        limiter.clear();
    }

    @Test
    void login_logsShortenedAddress_butNoFullAddressAndNoEmail(CapturedOutput output) throws Exception {
        badLogin("X-Real-IP", "203.0.113.57", "X-Forwarded-For", "198.51.100.23, 10.1.2.3");

        // Tomcat removed X-Real-IP when it used it as the client address.
        assertLogged(output, "Login address check: address=203.0.113.0/24 internal=false "
                + "headers=[X-Forwarded-For: 198.51.100.0/24 10.1.2.0/24]");
        assertNotLogged(output, "203.0.113.57");
        assertNotLogged(output, "198.51.100.23");
        assertNotLogged(output, "10.1.2.3");
        assertNotLogged(output, EMAIL);
    }

    @Test
    void login_withoutXRealIp_logsInternalAddressAndTheOtherHeaders(CapturedOutput output) throws Exception {
        badLogin("True-Client-IP", "203.0.113.57", "CF-Connecting-IP", "2001:db8:1:2::57");

        assertLogged(output, "internal=true "
                + "headers=[True-Client-IP: 203.0.113.0/24, CF-Connecting-IP: 2001:0db8:0001::/48]");
        assertNotLogged(output, "203.0.113.57");
        assertNotLogged(output, "2001:db8:1:2::57");
    }

    @Test
    void unreadableHeaderValues_areLoggedAsUnknown_andTheListIsCapped(CapturedOutput output) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.7");
        request.addHeader("True-Client-IP", "203.0.113.57\r\nFAKE LOG LINE");
        request.addHeader("X-Forwarded-For", EMAIL + ",192.0.2.1,192.0.2.2");
        request.addHeader("X-Forwarded-For", "192.0.2.3,192.0.2.4,198.51.100.23");

        LoginAddressLog.write(request);

        assertLogged(output, "address=10.0.0.0/24 internal=true headers=[True-Client-IP: unknown, "
                + "X-Forwarded-For: unknown 192.0.2.0/24 192.0.2.0/24 192.0.2.0/24 192.0.2.0/24 ...]");
        assertNotLogged(output, "FAKE LOG LINE");
        assertNotLogged(output, EMAIL);
        assertNotLogged(output, "198.51.100");
    }

    private void badLogin(String... headers) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .headers(headers)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"" + EMAIL + "\",\"password\":\"wrong-password\"}"))
                .build();
        int status = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        assertEquals(401, status);
    }

    private static void assertLogged(CapturedOutput output, String text) {
        assertTrue(output.getAll().contains(text), "Expected in the log: " + text);
    }

    private static void assertNotLogged(CapturedOutput output, String text) {
        assertFalse(output.getAll().contains(text), "Must not be in the log: " + text);
    }
}

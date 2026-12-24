package se.fcvaxjo.api.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TEMPORARY (issue #311). Writes one log line per login attempt, so we can see which address the API gets on Render.
 * How to read the line: docs/deploy-render.md.
 *
 * <p><b>To remove it (issue #159):</b> delete this class, LoginAddressLogTest, the section in docs/deploy-render.md
 * and the one line in AuthController
 * that calls {@link #write}.
 *
 * <p>Any caller can fake these headers. They are only logged here and never used for the lockout.
 * Every value goes through {@link ClientIpPrivacy#truncate}, which returns a shortened address or "unknown".
 * So a full address, an email or a fake log line sent in a header never reaches the log.
 *
 * <p><b>Note about X-Real-IP.</b> In prod, Tomcat's RemoteIpValve runs before this class. When it uses X-Real-IP
 * as the client address, it also removes that header from the request. So a missing X-Real-IP does not prove that
 * Render did not send it. The other headers in the list are left as they came.
 */
public final class LoginAddressLog {

    private static final Logger log = LoggerFactory.getLogger(LoginAddressLog.class);

    private static final List<String> HEADERS =
            List.of("X-Real-IP", "True-Client-IP", "CF-Connecting-IP", "X-Forwarded-For");

    private static final int MAX_ADDRESSES_PER_HEADER = 5;

    private LoginAddressLog() {
    }

    public static void write(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        // INFO is the default log level, and production does not change it.
        log.info("Login address check: address={} internal={} headers={}",
                ClientIpPrivacy.truncate(address), ClientIpPrivacy.isInternal(address), presentHeaders(request));
    }

    /** For example: [True-Client-IP: 203.0.113.0/24, X-Forwarded-For: 203.0.113.0/24 10.0.0.0/24]. */
    private static List<String> presentHeaders(HttpServletRequest request) {
        List<String> present = new ArrayList<>();
        for (String name : HEADERS) {
            List<String> values = Collections.list(request.getHeaders(name));
            if (!values.isEmpty()) {
                present.add(name + ": " + shorten(values));
            }
        }
        return present;
    }

    /** X-Forwarded-For can hold several addresses, separated by commas. Shortens each of the first few. */
    private static String shorten(List<String> headerValues) {
        String[] addresses = String.join(",", headerValues).split(",");
        List<String> shortened = new ArrayList<>();
        for (String address : addresses) {
            if (shortened.size() == MAX_ADDRESSES_PER_HEADER) {
                shortened.add("...");
                break;
            }
            shortened.add(ClientIpPrivacy.truncate(address.trim()));
        }
        return String.join(" ", shortened);
    }
}

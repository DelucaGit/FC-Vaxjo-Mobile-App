package se.fcvaxjo.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ClientIpPrivacyTest {

    @ParameterizedTest
    @CsvSource({
            "203.0.113.57, 203.0.113.0/24",
            "255.255.255.255, 255.255.255.0/24",
            "2001:db8:1:2::57, 2001:0db8:0001::/48"})
    void truncate_shortensARealAddress(String ip, String expected) {
        assertEquals(expected, ClientIpPrivacy.truncate(ip));
    }

    /**
     * Java looks up "999.999.999.999" in DNS, as if it were a hostname. Callers can send such values
     * in a header, so they must be refused before that.
     */
    @ParameterizedTest
    @ValueSource(strings = {"999.999.999.999", "256.1.1.1", "1.2.3", "example.com", ""})
    void truncate_refusesAnythingThatIsNotAnAddress(String ip) {
        assertEquals("unknown", ClientIpPrivacy.truncate(ip));
    }
}

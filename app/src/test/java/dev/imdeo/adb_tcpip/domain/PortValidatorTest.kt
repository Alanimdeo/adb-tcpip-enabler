package dev.imdeo.adb_tcpip.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortValidatorTest {

    private fun assertInvalid(input: String, error: PortError) {
        assertEquals(PortValidation.Invalid(error), PortValidator.validate(input))
    }

    private fun assertValid(input: String, port: Int) {
        assertEquals(PortValidation.Valid(port), PortValidator.validate(input))
    }

    @Test fun `empty is invalid`() = assertInvalid("", PortError.EMPTY)

    @Test fun `blank is invalid`() = assertInvalid("   ", PortError.EMPTY)

    @Test fun `text is non numeric`() {
        assertInvalid("abc", PortError.NON_NUMERIC)
        assertInvalid("55a5", PortError.NON_NUMERIC)
        assertInvalid("-1", PortError.NON_NUMERIC)
        assertInvalid("5555; reboot", PortError.NON_NUMERIC)
    }

    @Test fun `zero is out of range`() = assertInvalid("0", PortError.OUT_OF_RANGE)

    @Test fun `above max is out of range`() = assertInvalid("65536", PortError.OUT_OF_RANGE)

    @Test fun `huge number is out of range`() = assertInvalid("99999999999999999999", PortError.OUT_OF_RANGE)

    @Test fun `lower bound 1 is valid`() = assertValid("1", 1)

    @Test fun `default 5555 is valid`() = assertValid("5555", 5555)

    @Test fun `upper bound 65535 is valid`() = assertValid("65535", 65535)

    @Test fun `custom 5556 is valid`() = assertValid("5556", 5556)

    @Test fun `surrounding spaces are trimmed`() = assertValid(" 5555 ", 5555)

    @Test fun `error messages are korean`() {
        assertTrue(PortValidator.errorMessage(PortError.EMPTY).isNotBlank())
        assertTrue(PortValidator.errorMessage(PortError.NON_NUMERIC).isNotBlank())
        assertTrue(PortValidator.errorMessage(PortError.OUT_OF_RANGE).contains("65535"))
    }
}

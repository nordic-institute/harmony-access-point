package eu.domibus.api.property;

import eu.domibus.api.property.validators.DomibusPropertyValidator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.regex.PatternSyntaxException;

/**
 * @author Soumya Chandran
 * @since 5.2
 */
public class DomibusPropertyMetadataTypeTest {

    @ParameterizedTest
    @ValueSource(strings = {"localhost",
            "urn:oasis:names:tc:ebcore:partyid-type:unregistered",
            "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/responder",
            "/linux/path/",
            "c:/windows/path with spaces/~!@#$%^&()_+-=[]{};',.`/this_is_a_valid_windows_path",
            "file:///c:/windows/path/",
            "https://some-other-url:1234/url.aspx?param1=val&param2=val2+aaa",
            "this is invalid \r\b",
            "this is invalid <"
    })
    public void testURIValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.URI.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"50", "1-10", "-1", "?"})
    public void testConcurrencyValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.CONCURRENCY.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"eu.domibus.core.property.encryption.plugin.PasswordEncryptionExtServiceImplTest",
            "com.sun.xml.messaging.saaj.soap.ver1_2.SOAPMessageFactory1_2Impl",
            "?"})
    public void testClassValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.CLASS.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"domibus.backend.jms.replyQueue",
            "jms/domibus.backend.jms.replyQueue",
            "aaa>aaa"})
    public void testJndiValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.JNDI.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc_ABC@domibus-host.com",
            "abc_ABC@domibus-host.com ; second.address@example.org ",
            "invalid@@email.com"})
    public void testEmailValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.EMAIL.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"domibus-blue, domibus-123",
            "aaa;"})
    public void testCommaSeparatedListValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.COMMA_SEPARATED_LIST.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bdxr-transport-ebms3-as4-v1p0",
            "abc'abc"})
    public void testHyphenedNameValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.HYPHENED_NAME.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12.55", "12.555", "-12.55"})
    public void testPositiveDecimalValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.POSITIVE_DECIMAL.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "12555", "12.555", "-214"})
    public void testPositiveIntegerValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.POSITIVE_INTEGER.getValidator();
        validator.isValid(value);
    }


    @ParameterizedTest
    @ValueSource(strings = {"^[A-Za-z][A-Za-z0-9-_@.]*[A-Za-z0-9]$",
            "^[\\x20-\\x7E]*$",
            "]",
            "/"})
    public void testRegexPropertyValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.REGEXP.getValidator();
        validator.isValid(value);
        Assertions.assertThrows(PatternSyntaxException.class,
                () ->validator.isValid("\\"));
        Assertions.assertThrows(PatternSyntaxException.class,
                () ->validator.isValid("]["));
        Assertions.assertThrows(PatternSyntaxException.class,
                () ->validator.isValid("["));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[++", "[", "1*w", "9abc", "@.com"})
    public void testFreeTextValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.FREE_TEXT.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"^[\\\\x20-\\\\x7E]*$",
            "^[A-Za-z][A-Za-z0-9-_@.]*[A-Za-z0-9]$"})
    public void testPasswordValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.PASSWORD.getValidator();
        validator.isValid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {" 0 0/1 * * * ?",
            "0 0 0/1 * * ?",
            "0 0 0/1 ? * * *"})
    public void testCronValidator(String value) {
        DomibusPropertyValidator validator = DomibusPropertyMetadata.Type.CRON.getValidator();
        validator.isValid(value);
    }

}

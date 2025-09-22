package eu.domibus.core.rest.validators;

import eu.domibus.api.validators.CustomWhiteListed;
import eu.domibus.api.validators.SkipWhiteListed;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.validators.ObjectWhiteListed;
import org.apache.commons.lang3.ClassUtils;
import org.slf4j.Logger;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;

import jakarta.validation.ValidationException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Custom validator for classes that checks if all properties of type String and collections of String
 * do not contain any char from the blacklist but only chars from the whitelist
 *
 * @author Ion Perpegel
 * @since 4.1
 */
@Component
public class ObjectBlacklistValidator extends BaseBlacklistValidator<ObjectWhiteListed, Object> {

    public static final String ROOT = "root";
    private static final Logger LOG = DomibusLoggerFactory.getLogger(ObjectBlacklistValidator.class);

    private static ThreadLocal<String> messageHolder = ThreadLocal.withInitial(() -> ObjectWhiteListed.MESSAGE);

    @Override
    public String getErrorMessage() {
        return messageHolder.get();
    }

    @Override
    public ValidationResult validateWithEmptyWhitelist(Object obj, CustomWhiteListed customAnnotation) {
        LOG.debug("Validating recursively the object properties [{}]", obj);
        try {
            validate(obj, ROOT, customAnnotation);
            LOG.debug("All object properties [{}] are valid.", obj);
            return ValidationResult.valid();
        } catch (DomibusStringValidationException ex) {
            LOG.debug("At least one of the object properties [" + obj + "] is not valid", ex);
            return ex.getValidationResult();
        } catch (ValidationException ex) {
            LOG.debug("At least one of the object properties [" + obj + "] is not valid", ex);
            return ValidationResult.invalid(Collections.emptyList());
        }
    }

    protected void validate(Object obj, String path, CustomWhiteListed customAnnotation) {
        if (obj == null) {
            LOG.debug("Object [{}] to validate is null, exiting.", path);
            return;
        }
        if (obj.getClass().getAnnotation(SkipWhiteListed.class) != null) {
            return;
        }
        if (obj instanceof String) {
            LOG.debug("Validating object String property [{}]:[{}]", path, obj);
            ValidationResult validationResult = validateValue((String) obj, customAnnotation);
            if (validationResult.isInvalid()) {
                messageHolder.set(ObjectWhiteListed.MESSAGE + path);
                throw new DomibusStringValidationException(messageHolder.get(), validationResult);
            }
        } else if (obj instanceof Object[]) {
            LOG.debug("Validating object array property [{}]:[{}]", path, obj);
            validate(Arrays.asList((Object[]) obj), path, customAnnotation);
        } else if (obj instanceof List<?>) {
            LOG.debug("Validating object List property [{}]:[{}]", path, obj);
            List<?> list = ((List<?>) obj);
            for (int i = 0; i < list.size(); i++) {
                validate(list.get(i), path + "[" + (i + 1) + "]", customAnnotation);
            }
        } else if (obj instanceof Iterable<?>) {
            LOG.debug("Validating object Iterable property [{}]:[{}]", path, obj);
            ((Iterable<?>) obj).forEach(el -> validate(el, path + "[one of the elements]", customAnnotation));
        } else if (obj instanceof Map<?, ?>) {
            LOG.debug("Validating object Map property [{}]:[{}]", path, obj);
            ((Map<?, ?>) obj).forEach((key, val) -> validate(val, path + "[" + key + "]", customAnnotation));
        } else if (!isPrimitive(obj)) {
            LOG.debug("Validating all object non-primitive properties [{}]:[{}]", path, obj);
            ReflectionUtils.doWithFields(obj.getClass(),
                    field -> {
                        boolean inaccessibleField = !field.isAccessible();
                        if (inaccessibleField) {
                            field.setAccessible(true); //NOSONAR the accessibility level is restored after the validation
                        }
                        Object value = ReflectionUtils.getField(field, obj);
                        validate(value, ROOT.equals(path) ? field.getName() : path + "->" + field.getName(), field.getAnnotation(CustomWhiteListed.class));
                        if (inaccessibleField) {
                            field.setAccessible(false); //NOSONAR restore original accessibility level
                        }
                    },
                    field -> (field.getAnnotation(SkipWhiteListed.class) == null)
            );
        }
    }

    private boolean isPrimitive(Object obj) {
        return ClassUtils.isPrimitiveOrWrapper(obj.getClass())
                || obj.getClass().isEnum()
                || isDate(obj);
    }

    private boolean isDate(Object obj) {
        Class<?> cls = obj.getClass();
        return cls.equals(Date.class) || cls.equals(Timestamp.class) || cls.equals(LocalDate.class) || cls.equals(LocalDateTime.class);
    }

}

package eu.domibus.core.alerts.service;

import eu.domibus.api.user.UserBase;
import eu.domibus.core.user.UserLoginErrorReason;

import java.util.function.BooleanSupplier;

/**
 * @author Ion Perpegel
 * @since 4.1
 */
public interface UserAlertsService {
    void triggerPasswordExpirationEvents(BooleanSupplier shouldStop);

    void triggerLoginEvents(String userName, UserLoginErrorReason userLoginErrorReason);

    void triggerDisabledEvent(UserBase user);

    void triggerEnabledEvent(UserBase user);

}

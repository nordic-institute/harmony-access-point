package eu.domibus.core.user.plugin.security.password;

import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.core.user.UserPasswordHistory;

import jakarta.persistence.Entity;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * @author Ion Perpegel
 * @since 4.1
 */

@Entity
@Table(name = "TB_PLUGIN_USER_PASSWD_HISTORY")
@NamedQueries({
        // Total order, date then identifier: see ConsoleUserPasswordHistory.
        @NamedQuery(name = "PluginUserPasswordHistory.findPasswords",
                query = "from PluginUserPasswordHistory where user=:USER order by passwordChangeDate DESC, entityId DESC"),
})
public class PluginUserPasswordHistory extends UserPasswordHistory<AuthenticationEntity> {

    public PluginUserPasswordHistory() {
        super();
    }

    public PluginUserPasswordHistory(AuthenticationEntity user, String password, LocalDateTime passwordChangeDate) {
        super(user, password, passwordChangeDate);
    }

}

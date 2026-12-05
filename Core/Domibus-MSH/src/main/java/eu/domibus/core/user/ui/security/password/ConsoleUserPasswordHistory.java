package eu.domibus.core.user.ui.security.password;

import eu.domibus.core.user.ui.User;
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
@Table(name = "TB_USER_PASSWORD_HISTORY")
@NamedQueries({
        // The change date holds whole seconds on the engines Harmony deploys on, so passwords
        // changed inside one second share it. The identifier completes the order, and it has to,
        // because this one order decides both which entries the reuse check reads and which ones
        // are kept when the history is trimmed. Left partial, an entry still inside the retained
        // window can be deleted and the password it held becomes reusable.
        @NamedQuery(name = "ConsoleUserPasswordHistory.findPasswords",
                query = "from ConsoleUserPasswordHistory where user=:USER order by passwordChangeDate DESC, entityId DESC"),
})
public class ConsoleUserPasswordHistory extends UserPasswordHistory<User> {

    public ConsoleUserPasswordHistory() {
        super();
    }

    public ConsoleUserPasswordHistory(User user, String password, LocalDateTime passwordChangeDate) {
        super(user, password, passwordChangeDate);
    }

}

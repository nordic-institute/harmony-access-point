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
        @NamedQuery(name = "ConsoleUserPasswordHistory.findPasswords",
                query = "from ConsoleUserPasswordHistory where user=:USER order by passwordChangeDate DESC"),
})
public class ConsoleUserPasswordHistory extends UserPasswordHistory<User> {

    public ConsoleUserPasswordHistory() {
        super();
    }

    public ConsoleUserPasswordHistory(User user, String password, LocalDateTime passwordChangeDate) {
        super(user, password, passwordChangeDate);
    }

}

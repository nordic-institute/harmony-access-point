package eu.domibus.core.user.ui;

import eu.domibus.core.user.UserDaoBase;

import java.util.Collection;
import java.util.List;

/**
 * @author Thomas Dussart
 * @since 3.3
 */
public interface UserDao extends UserDaoBase<User> {
    List<User> listUsers();

    void create(final User user);

    User loadUserByUsername(String userName);

    User loadActiveUserByUsername(String userName);

    /**
     * Every user carrying the name, deleted ones included, which is the population the unique
     * constraint on USER_NAME really governs. The caller sees the cardinality instead of a row.
     */
    List<User> findByUserNameIncludingDeleted(String userName);

    void update(final User entity);

    void delete(final User deleteUser);

    void delete(final Collection<User> delete);

    void flush();
}

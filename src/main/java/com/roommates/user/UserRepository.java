package com.roommates.user;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface UserRepository {
    User save(User user);
    Optional<User> findById(Long id);

    /** Satırı transaction sonuna kadar yazma kilidiyle okur. "Say, sonra ekle" yapan işlemin ilk erişimidir. */
    Optional<User> findByIdForUpdate(Long id);

    List<User> findAll();
    User update(User user);
    void delete(User user);

    List<User> findByEnabled(Boolean enabled);

    /** Rolleri yüklü tek sayfa; {@code orderBy} yalnız {@code SortParser} çıktısı olmalıdır. */
    List<User> search(Boolean enabled, PageQuery page, String orderBy);

    long count(Boolean enabled);

    Optional<User> findByUsername(String username);

    Optional<User> findByUsernameWithRoles(String username);

    Optional<User> findByIdWithRoles(Long id);

    Optional<User> findByEmail(String email);

    /** {@code role} rolündeki etkin kullanıcıların numaraları, artan sırada. */
    List<Long> findEnabledIdsByRole(String role);

    /** {@code role} rolündeki bütün kullanıcıların numaraları, artan sırada. */
    List<Long> findIdsByRole(String role);

    void flush();
}

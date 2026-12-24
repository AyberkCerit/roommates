package com.roommates.account;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.account.dto.MePatchRequest;
import com.roommates.account.dto.MeResponse;
import com.roommates.account.dto.PasswordChangeRequest;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.user.UserUniqueness;

@Service
public class AccountServiceImpl implements AccountService {
    private final UserRepository kullaniciDeposu;
    private final UserUniqueness benzersizlik;
    private final PasswordEncoder parolaSifreleyici;

    public AccountServiceImpl(UserRepository kullaniciDeposu,
                              UserUniqueness benzersizlik,
                              PasswordEncoder parolaSifreleyici) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.benzersizlik = benzersizlik;
        this.parolaSifreleyici = parolaSifreleyici;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponse find(Long userId) {
        return MeResponse.from(kullaniciyiBul(userId));
    }

    @Override
    @Transactional
    public MeResponse patch(Long userId, MePatchRequest istek) {
        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        User kullanici = kullaniciyiBul(userId);
        if (istek.email() != null) {
            benzersizlik.checkEmail(istek.email(), userId);
            kullanici.setEmail(istek.email());
        }
        if (istek.displayName() != null) {
            kullanici.setDisplayName(istek.displayName());
        }

        return MeResponse.from(kullaniciDeposu.update(kullanici));
    }

    @Override
    @Transactional
    public void changePassword(Long userId, PasswordChangeRequest istek) {
        User kullanici = kullaniciyiBul(userId);

        // 401 değil 400: istemcinin oturumu düşmemeli.
        if (!parolaSifreleyici.matches(istek.currentPassword(), kullanici.getPassword())) {
            throw new InvalidRequestException("Mevcut parola hatalı");
        }
        kullanici.setPassword(parolaSifreleyici.encode(istek.newPassword()));
    }

    private User kullaniciyiBul(Long id) {
        return kullaniciDeposu.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı", id));
    }
}

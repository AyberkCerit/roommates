package com.roommates.account;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.account.dto.AccountDeletionRequest;
import com.roommates.account.dto.MePatchRequest;
import com.roommates.account.dto.MeResponse;
import com.roommates.account.dto.PasswordChangeRequest;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.user.User;
import com.roommates.user.UserEraser;
import com.roommates.user.UserRepository;
import com.roommates.user.UserUniqueness;

@Service
public class AccountServiceImpl implements AccountService {
    private final UserRepository kullaniciDeposu;
    private final UserUniqueness benzersizlik;
    private final PasswordEncoder parolaSifreleyici;
    private final UserEraser kullaniciSilici;

    public AccountServiceImpl(UserRepository kullaniciDeposu,
                              UserUniqueness benzersizlik,
                              PasswordEncoder parolaSifreleyici,
                              UserEraser kullaniciSilici) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.benzersizlik = benzersizlik;
        this.parolaSifreleyici = parolaSifreleyici;
        this.kullaniciSilici = kullaniciSilici;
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
        parolayiDogrula(istek.currentPassword(), kullanici);
        kullanici.setPassword(parolaSifreleyici.encode(istek.newPassword()));
    }

    // Transaction'sızdır: parola doğrulaması yavaştır ve kilit tutulurken yapılmaz. Silen transaction
    // kullanıcıyı yeniden, kilitleyerek okur.
    @Override
    public void delete(Long userId, AccountDeletionRequest istek) {
        parolayiDogrula(istek.password(), kullaniciyiBul(userId));
        kullaniciSilici.erase(userId);
    }

    // 401 değil 400: istemcinin oturumu düşmemeli.
    private void parolayiDogrula(String parola, User kullanici) {
        if (!parolaSifreleyici.matches(parola, kullanici.getPassword())) {
            throw new InvalidRequestException("Mevcut parola hatalı");
        }
    }

    private User kullaniciyiBul(Long id) {
        return kullaniciDeposu.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı", id));
    }
}

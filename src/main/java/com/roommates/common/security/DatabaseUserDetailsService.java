package com.roommates.common.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.roommates.user.Role;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final UserRepository kullaniciDeposu;

    public DatabaseUserDetailsService(UserRepository kullaniciDeposu) {
        this.kullaniciDeposu = kullaniciDeposu;
    }

    @Override
    public UserDetails loadUserByUsername(String kullaniciAdi) throws UsernameNotFoundException {
        Optional<User> bulunan = kullaniciDeposu.findByUsernameWithRoles(kullaniciAdi);
        if (bulunan.isEmpty()) {
            throw new UsernameNotFoundException("Kullanıcı bulunamadı");
        }
        User kullanici = bulunan.get();

        Set<Role> roller = kullanici.getRoles();
        List<GrantedAuthority> yetkiler = new ArrayList<>();
        for (Role rol : roller) {
            yetkiler.add(new SimpleGrantedAuthority(rol.getName()));
        }

        return new DatabaseUserDetails(kullanici.getId(), kullanici.getUsername(), kullanici.getPassword(),
                kullanici.isEnabled(), yetkiler);
    }
}

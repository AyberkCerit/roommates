package com.roommates.room;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.roommates.user.User;

/** Özel odaya katılmayı sağlayan kod (UYE-03). İptal edilen ve süresi geçen kayıtlar silinmez. */
@Entity
// İptal yalnız revoked sütununu yazar; oluşturanı bu arada silinmiş bir satır eski değeriyle yazılmaz.
@DynamicUpdate
@Table(name = "room_invites", uniqueConstraints = @UniqueConstraint(columnNames = "code"))
public class RoomInvite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Room room;

    // Oluşturan hesap silinirse boşalır.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User createdBy;

    @Column(name = "code", nullable = false, length = InviteCode.UZUNLUK)
    private String code;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RoomInvite() {
    }

    public RoomInvite(Room room, User createdBy, String code, Instant expiresAt, Instant createdAt) {
        this.room = room;
        this.createdBy = createdBy;
        this.code = code;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    /** İptal edilmemiş ve süresi dolmamış mı? Kod, {@code expiresAt} anından itibaren geçersizdir. */
    public boolean isValidAt(Instant now) {
        return !revoked && (expiresAt == null || now.isBefore(expiresAt));
    }

    public void revoke() {
        this.revoked = true;
    }

    public Long getId() {
        return id;
    }

    public Room getRoom() {
        return room;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public String getCode() {
        return code;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

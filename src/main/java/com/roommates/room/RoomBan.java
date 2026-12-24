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

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.roommates.user.User;

/** Odadan çıkarılan kullanıcı, engel kaldırılana kadar yeniden katılamaz (UYE-09). */
@Entity
@Table(name = "room_bans", uniqueConstraints = @UniqueConstraint(columnNames = {"room_id", "user_id"}))
public class RoomBan {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Room room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @Column(name = "banned_at", nullable = false)
    private Instant bannedAt;

    protected RoomBan() {
    }

    public RoomBan(Room room, User user, Instant bannedAt) {
        this.room = room;
        this.user = user;
        this.bannedAt = bannedAt;
    }

    public Long getId() {
        return id;
    }

    public Room getRoom() {
        return room;
    }

    public User getUser() {
        return user;
    }

    public Instant getBannedAt() {
        return bannedAt;
    }
}

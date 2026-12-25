package com.roommates.study;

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

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.roommates.user.User;

/** Bir kullanıcının bir oturumdaki tek katılımı; yeniden katılan yeni satır alır. */
@Entity
@DynamicUpdate
@Table(name = "study_participants")
public class StudyParticipant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private StudySession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    protected StudyParticipant() {
    }

    public StudyParticipant(StudySession session, User user, Instant joinedAt) {
        this.session = session;
        this.user = user;
        this.joinedAt = joinedAt;
    }

    /**
     * Katılımı bitirir; ayrılış, oturumun bitmesi gereken andan sonra ve katılıştan önce olamaz (saat geri
     * alınmış olabilir).
     */
    public void leave(Instant at) {
        Instant sinir = session.scheduledEnd();
        Instant an = sinir != null && sinir.isBefore(at) ? sinir : at;
        this.leftAt = an.isBefore(joinedAt) ? joinedAt : an;
    }

    public StudySession getSession() {
        return session;
    }

    public User getUser() {
        return user;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Instant getLeftAt() {
        return leftAt;
    }
}

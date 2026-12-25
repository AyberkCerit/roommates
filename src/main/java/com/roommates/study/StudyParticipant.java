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

/**
 * Bir kullanıcının bir oturumdaki tek katılımı; yeniden katılan yeni satır alır. Oturumun odası silinince
 * kullanıcının satırları tek geçmiş kaydında birleşir.
 */
@Entity
@DynamicUpdate
@Table(name = "study_participants")
public class StudyParticipant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    /** Oturumu odasıyla silinmiş katılımda {@code null}; aşağıdaki üç alan o zaman doludur (ODA-11). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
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

    @Column(name = "room_name", length = 100)
    private String roomName;

    @Column(name = "session_title", length = 100)
    private String sessionTitle;

    @Column(name = "focus_seconds")
    private Long focusSeconds;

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

    /**
     * Katılımı, silinecek oturumundan ayırıp kullanıcının o oturumdaki tek geçmiş kaydına çevirir.
     *
     * @param katilim kullanıcının oturumdaki bütün katılımlarının özeti; açık katılım kalmamış olmalıdır
     */
    void keepAsHistory(String room, String title, StudyAttendance katilim) {
        this.roomName = room;
        this.sessionTitle = title;
        this.joinedAt = katilim.firstJoin();
        this.leftAt = katilim.lastLeave();
        this.focusSeconds = katilim.focusSeconds();
        this.session = null;
    }

    public String getRoomName() {
        return roomName;
    }

    public String getSessionTitle() {
        return sessionTitle;
    }

    public Long getFocusSeconds() {
        return focusSeconds;
    }

    public Long getId() {
        return id;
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

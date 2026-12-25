package com.roommates.interview;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

import com.roommates.room.Room;
import com.roommates.user.User;

@Entity
// Yalnız değişen sütunlar yazılır; bayat okunmuş bir satır başka bir isteğin değişikliğini geri almaz.
@DynamicUpdate
@Table(name = "interview_sessions")
public class InterviewSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "topic", nullable = false, length = 100)
    private String topic;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 20)
    private InterviewCategory category;

    @Column(name = "question_round1", nullable = false, length = 500)
    private String questionRound1;

    /** İkinci tur başlayana kadar {@code null}. */
    @Column(name = "question_round2", length = 500)
    private String questionRound2;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InterviewStatus status;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    /** Odası silinen tamamlanmış oturumda {@code null}; oturum yalnız geçmiş için durur (ODA-11). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Room room;

    /** Silinen odanın adı; odası duran oturumda {@code null}. */
    @Column(name = "room_name", length = 100)
    private String roomName;

    /** Hesabı silinen mülakatçı için {@code null}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interviewer_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User interviewer;

    /** Hesabı silinen aday için {@code null}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User candidate;

    protected InterviewSession() {
    }

    public InterviewSession(String topic, InterviewCategory category, String question, InterviewStatus status,
                            Instant scheduledAt, Room room, User interviewer, User candidate) {
        this.topic = topic;
        this.category = category;
        this.questionRound1 = question;
        this.status = status;
        this.scheduledAt = scheduledAt;
        this.room = room;
        this.interviewer = interviewer;
        this.candidate = candidate;
    }

    public Long getId() {
        return id;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public InterviewCategory getCategory() {
        return category;
    }

    public void setCategory(InterviewCategory category) {
        this.category = category;
    }

    public String getQuestionRound1() {
        return questionRound1;
    }

    public void setQuestionRound1(String questionRound1) {
        this.questionRound1 = questionRound1;
    }

    public String getQuestionRound2() {
        return questionRound2;
    }

    public void setQuestionRound2(String questionRound2) {
        this.questionRound2 = questionRound2;
    }

    public InterviewStatus getStatus() {
        return status;
    }

    public void setStatus(InterviewStatus status) {
        this.status = status;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public void setScheduledAt(Instant scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    /**
     * Oturum açıldığı odada kalır, yalnız oda silinirken boşalır; oda kilidinin kuralı buna dayanır
     * ({@link com.roommates.room.RoomAccess#lockRoom}).
     */
    public Room getRoom() {
        return room;
    }

    /** Odanın bugünkü adı; oda silinmişse saklanan adı. */
    public String getRoomName() {
        return room != null ? room.getName() : roomName;
    }

    public User getInterviewer() {
        return interviewer;
    }

    public void setInterviewer(User interviewer) {
        this.interviewer = interviewer;
    }

    public User getCandidate() {
        return candidate;
    }

    public void setCandidate(User candidate) {
        this.candidate = candidate;
    }

    /**
     * O anki turda soruyu soran katılımcı; ikinci turda roller değişir, tamamlanmış oturumda {@code null}. Turu
     * ilerletme ve koç önerisini görme hakkı buna bağlıdır. O turun kişisinin hesabı silinmişse de {@code null}.
     */
    public User currentInterviewer() {
        return switch (status) {
            case SCHEDULED, ROUND_1 -> interviewer;
            case ROUND_2 -> candidate;
            case COMPLETED -> null;
        };
    }

    public boolean isParticipant(Long userId) {
        return interviewer != null && userId.equals(interviewer.getId())
                || candidate != null && userId.equals(candidate.getId());
    }
}

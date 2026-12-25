package com.roommates.interview;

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

@Entity
// Hesap silinirken author_id veya receiver_id veritabanında boşalır; düzenleme onu eski değeriyle geri yazmamalı.
@DynamicUpdate
@Table(name = "interview_feedbacks", uniqueConstraints = @UniqueConstraint(
        name = "uk_interview_feedbacks_session_author", columnNames = {"session_id", "author_id"}))
public class InterviewFeedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private InterviewSession session;

    /** Hesabı silinen yazar için {@code null}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User author;

    /** Hesabı silinen alıcı için {@code null}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receiver_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User receiver;

    @Column(name = "technical", nullable = false)
    private int technical;

    @Column(name = "communication", nullable = false)
    private int communication;

    @Column(name = "problem_solving", nullable = false)
    private int problemSolving;

    @Column(name = "comment", length = 2000)
    private String comment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "edited_at")
    private Instant editedAt;

    protected InterviewFeedback() {
    }

    public InterviewFeedback(InterviewSession session, User author, User receiver, int technical, int communication,
                             int problemSolving, String comment, Instant createdAt) {
        this.session = session;
        this.author = author;
        this.receiver = receiver;
        this.technical = technical;
        this.communication = communication;
        this.problemSolving = problemSolving;
        this.comment = comment;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public InterviewSession getSession() {
        return session;
    }

    public User getAuthor() {
        return author;
    }

    public User getReceiver() {
        return receiver;
    }

    public int getTechnical() {
        return technical;
    }

    public int getCommunication() {
        return communication;
    }

    public int getProblemSolving() {
        return problemSolving;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getEditedAt() {
        return editedAt;
    }

    public void edit(int technical, int communication, int problemSolving, String comment, Instant at) {
        this.technical = technical;
        this.communication = communication;
        this.problemSolving = problemSolving;
        this.comment = comment;
        this.editedAt = at;
    }
}

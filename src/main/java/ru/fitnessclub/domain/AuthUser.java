package ru.fitnessclub.domain;

/** Пользователь, определённый по JWT-токену. */
public class AuthUser {
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_TRAINER = "trainer";
    public static final String ROLE_CLIENT = "client";

    private final long id;
    private final String email;
    private final String role;

    public AuthUser(long id, String email, String role) {
        this.id = id;
        this.email = email;
        this.role = role;
    }

    public long getId() { return id; }
    public String getEmail() { return email; }
    public String getRole() { return role; }
    public boolean isAdmin() { return ROLE_ADMIN.equals(role); }
    public boolean isTrainer() { return ROLE_TRAINER.equals(role); }
    public boolean isClient() { return ROLE_CLIENT.equals(role); }
}

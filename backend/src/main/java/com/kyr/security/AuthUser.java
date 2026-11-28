package com.kyr.security;

/**
 * The authenticated caller. {@code guest} users can chat but nothing is persisted for them.
 */
public record AuthUser(String uid, String email, boolean guest) {

    public static final AuthUser DEV = new AuthUser("dev-user", "dev@localhost", false);

    public static AuthUser guest(String clientKey) {
        return new AuthUser("guest:" + clientKey, null, true);
    }
}

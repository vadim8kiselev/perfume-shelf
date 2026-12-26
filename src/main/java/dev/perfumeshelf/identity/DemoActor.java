package dev.perfumeshelf.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;

/** Server-assigned anonymous identity until account login is introduced. */
public final class DemoActor {
    private static final String OWNER = DemoActor.class.getName() + ".owner";

    private static final String ACCOUNT = DemoActor.class.getName() + ".account";
    private DemoActor() {}

    static void bindAccount(HttpServletRequest request, UUID account) {
        request.setAttribute(ACCOUNT, account);
    }

    public static UUID existing(HttpServletRequest request) {
        if (request.getAttribute(ACCOUNT) instanceof UUID account) return account;
        HttpSession session = request.getSession(false);
        return session == null ? null : (UUID) session.getAttribute(OWNER);
    }

    public static UUID ensure(HttpServletRequest request) {
        if (request.getAttribute(ACCOUNT) instanceof UUID account) return account;
        HttpSession session = request.getSession();
        synchronized (session) {
            UUID owner = (UUID) session.getAttribute(OWNER);
            if (owner == null) {
                owner = UUID.randomUUID();
                session.setAttribute(OWNER, owner);
            }
            return owner;
        }
    }
}

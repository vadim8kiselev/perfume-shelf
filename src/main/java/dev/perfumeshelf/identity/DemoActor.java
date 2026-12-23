package dev.perfumeshelf.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;

/** Server-assigned anonymous identity until account login is introduced. */
public final class DemoActor {
    private static final String OWNER = DemoActor.class.getName() + ".owner";

    private DemoActor() {}

    public static UUID existing(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : (UUID) session.getAttribute(OWNER);
    }

    public static UUID ensure(HttpServletRequest request) {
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

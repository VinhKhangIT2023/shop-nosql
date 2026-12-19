package thesis.webplatform.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import thesis.webplatform.account.AccountPrincipal;

/** Presentation only; AccountSessionFilter still validates current authorization. */
@ControllerAdvice
public class UiLayoutAdvice {
    private final boolean mediaEnabled;
    public UiLayoutAdvice(@Value("${thesis.media.enabled:false}") boolean mediaEnabled) {
        this.mediaEnabled = mediaEnabled;
    }
    public record Layout(boolean authenticated, boolean admin, boolean restricted,
                         boolean mediaEnabled, String path, String displayName, String initials) {
        public Layout(boolean authenticated, boolean admin, boolean restricted, boolean mediaEnabled, String path) {
            this(authenticated, admin, restricted, mediaEnabled, path, admin ? "Quản trị viên" : "Thành viên Shop", admin ? "AD" : "TV");
        }
    }
    @ModelAttribute("uiAdminOwner")
    public String adminOwner(Authentication authentication,HttpServletRequest request) {
        String value="";
        if(authentication!=null&&authentication.getPrincipal() instanceof AccountPrincipal p
                &&p.role()==thesis.webplatform.account.Account.Role.ADMIN&&!p.mustChangePassword()) {
            value=p.id()+":"+p.securityRevision();
        }
        request.setAttribute("uiAdminOwner",value);
        return value;
    }
    @ModelAttribute("ui")
    public Layout layout(Authentication authentication, HttpServletRequest request) {
        boolean authenticated = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        boolean admin = authenticated && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
        boolean restricted = authenticated && authentication.getPrincipal() instanceof AccountPrincipal principal
                && principal.mustChangePassword();
        String displayName = admin ? "Quản trị viên" : "Thành viên Shop";
        if (authenticated && authentication.getPrincipal() instanceof AccountPrincipal principal
                && principal.displayName() != null && !principal.displayName().isBlank()) {
            displayName = principal.displayName().trim();
        }
        String initials = computeInitials(displayName, admin ? "AD" : "TV");
        var layout = new Layout(authenticated, admin, restricted, mediaEnabled, request.getRequestURI(), displayName, initials);
        // Exception resolvers use a fresh model (for example a malformed catalog filter).
        // Keep the same safe presentation state available to their error templates.
        request.setAttribute("ui", layout);
        return layout;
    }
    private static String computeInitials(String name, String fallback) {
        if (name == null || name.isBlank()) return fallback;
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2) {
            int first = parts[0].codePointAt(0);
            int last = parts[parts.length - 1].codePointAt(0);
            return (new String(Character.toChars(first)) + new String(Character.toChars(last))).toUpperCase(java.util.Locale.ROOT);
        }
        String single = parts[0];
        int len = single.codePointCount(0, single.length());
        int end = single.offsetByCodePoints(0, Math.min(2, len));
        return single.substring(0, end).toUpperCase(java.util.Locale.ROOT);
    }
}

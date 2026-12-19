package thesis.webplatform.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AccountController {
    private final AccountService accounts;
    @org.springframework.beans.factory.annotation.Value("${thesis.account.auto-verify-local:false}")
    private boolean autoVerifyLocal = false;
    public AccountController(AccountService accounts) { this.accounts=accounts; }
    @org.springframework.web.bind.annotation.ModelAttribute
    void privacy(HttpServletResponse response) { response.setHeader("Cache-Control","no-store");response.setHeader("Referrer-Policy","no-referrer"); }

    @GetMapping("/auth/register") String registerForm(HttpServletRequest request, HttpServletResponse response) {
        response.setBufferSize(65536);
        var csrf = (org.springframework.security.web.csrf.CsrfToken) request.getAttribute(org.springframework.security.web.csrf.CsrfToken.class.getName());
        if (csrf != null) csrf.getToken();
        return "account/register";
    }
    @GetMapping("/auth/login") String loginForm(@RequestParam(required=false) String next,HttpServletRequest request,HttpServletResponse response,Model model) {
        response.setBufferSize(65536);
        var csrf = (org.springframework.security.web.csrf.CsrfToken) request.getAttribute(org.springframework.security.web.csrf.CsrfToken.class.getName());
        if (csrf != null) csrf.getToken();
        if(next!=null)AccountNavigation.remember(request,next);
        model.addAttribute("loginTarget",AccountNavigation.target(request));return "account/login";
    }
    @GetMapping("/account/password") String passwordForm() { return "account/password"; }

    @PostMapping("/auth/register")
    String register(@RequestParam Map<String,String> input,Model model,HttpServletResponse response,RedirectAttributes redirect) {
        try {
            rejectIdentityOverrides(input);
            accounts.register(input.get("email"),input.get("display_name"),input.get("password"),input.get("confirmation"));
            if (autoVerifyLocal) {
                redirect.addFlashAttribute("registeredSuccess", true);
                return "redirect:/auth/login";
            }
            return "account/registered";
        } catch (AccountInputException ex) {
            response.setStatus(422);
            model.addAttribute("errors",ex.fields());
        } catch (DataIntegrityViolationException ex) {
            // Exception is caught outside the service transaction, including UNIQUE races.
            response.setStatus(409);
            model.addAttribute("errors",Map.of("email","Không thể đăng ký với thông tin này. Vui lòng kiểm tra lại email."));
        } catch (org.springframework.dao.DataAccessException ex) {
            response.setStatus(503);
            model.addAttribute("errors",Map.of("form","Chưa thể đăng ký lúc này. Vui lòng thử lại sau."));
        }
        // Never put the full request/password/confirmation into a view model or flash attributes.
        model.addAttribute("formEmail",safeField(input.get("email"),254));
        model.addAttribute("formName",safeField(input.get("display_name"),120));
        return "account/register";
    }

    @PostMapping("/auth/password/change")
    String change(@AuthenticationPrincipal AccountPrincipal principal, @RequestParam Map<String,String> input,
                  Model model,HttpServletRequest request,HttpServletResponse response) {
        if (principal==null) { response.setStatus(401); return "account/login"; }
        try {
            rejectIdentityOverrides(input);
            accounts.changePassword(principal,input.get("current_password"),input.get("new_password"),input.get("confirmation"));
            String target=AccountNavigation.target(request);
            var session=request.getSession(false);
            if (session!=null) session.invalidate();
            SecurityContextHolder.clearContext();
            return "redirect:"+AccountNavigation.loginAfterChange(target);
        } catch (AccountInputException ex) {
            response.setStatus(422);
            model.addAttribute("errors",ex.fields());
            return "account/password";
        } catch (BadCredentialsException ex) {
            var session=request.getSession(false);
            if (session!=null) session.invalidate();
            SecurityContextHolder.clearContext();
            response.setStatus(401);
            model.addAttribute("loginError",true);
            return "account/login";
        } catch (org.springframework.dao.DataAccessException ex) {
            response.setStatus(503);model.addAttribute("errors",Map.of("form","Chưa thể đổi mật khẩu lúc này. Vui lòng thử lại sau."));return "account/password";
        }
    }

    private static String safeField(String value,int limit) {
        if(value==null||value.codePointCount(0,value.length())>limit||value.chars().anyMatch(Character::isISOControl))return "";
        return value;
    }

    private void rejectIdentityOverrides(Map<String,String> input) {
        if (input.containsKey("role") || input.containsKey("owner_id") || input.containsKey("account_id")) {
            throw new AccountInputException(Map.of("form","Thông tin gửi lên chưa hợp lệ."));
        }
    }
}

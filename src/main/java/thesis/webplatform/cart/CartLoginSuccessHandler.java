package thesis.webplatform.cart;

import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import thesis.webplatform.account.AccountPrincipal;

@Component
public class CartLoginSuccessHandler implements AuthenticationSuccessHandler {
    public static final String NOTICE=CartLoginSuccessHandler.class.getName()+".notice";
    public record MergeNotice(long owner,String message,boolean pending) {}
    private final CartService carts;
    public CartLoginSuccessHandler(CartService carts){this.carts=carts;}
    @Override public void onAuthenticationSuccess(HttpServletRequest request,HttpServletResponse response,Authentication authentication) throws IOException {
        var account=(AccountPrincipal)authentication.getPrincipal();
        if(account.mustChangePassword()){response.sendRedirect(request.getContextPath()+"/account/password");return;}
        request.getSession().removeAttribute(NOTICE);
        boolean isAdmin=account.role()==thesis.webplatform.account.Account.Role.ADMIN;
        String hash=CartCookie.readHash(request);
        if(hash!=null&&!isAdmin){
            try{var result=carts.merge(account,hash);if(result.consumed()){CartCookie.clear(request,response);request.getSession().setAttribute(NOTICE,new MergeNotice(account.id(),"Đã gộp giỏ khách vào giỏ tài khoản. Hãy kiểm giá và các dòng có cảnh báo trước khi mua.",false));}}
            catch(CartRequestException|DataAccessException e){
                // Login succeeds, but the guest source must remain available for an explicit retry.
                request.getSession().setAttribute(NOTICE,new MergeNotice(account.id(),"Chưa gộp được giỏ khách. Bạn đang xem giỏ tài khoản; nguồn khách vẫn được giữ. Đăng xuất rồi đăng nhập lại để thử gộp. Chưa thực hiện mua hàng.",true));
            }
        }
        String target=thesis.webplatform.account.AccountNavigation.consume(request);
        if(target==null||"/cart".equals(target)||(isAdmin&&"/checkout".equals(target)))target="/";
        response.sendRedirect(request.getContextPath()+target);
    }
}

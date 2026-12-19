package thesis.webplatform.payment;

import jakarta.servlet.http.*;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
public class PaymentCallbackController {
    private final ObjectProvider<VnpayProtocol> protocols;
    private final PaymentTransitions transitions;
    public PaymentCallbackController(ObjectProvider<VnpayProtocol> protocols,PaymentTransitions transitions){this.protocols=protocols;this.transitions=transitions;}
    @GetMapping("/payments/vnpay/return")
    public String returned(HttpServletResponse response){response.setHeader("Cache-Control","no-store");response.setHeader("Referrer-Policy","no-referrer");return "payment/return";}
    @GetMapping("/payments/vnpay/ipn") @ResponseBody
    public ResponseEntity<Map<String,String>> ipn(HttpServletRequest request){
        if(request.getContentLengthLong()>0||request.getHeader("Transfer-Encoding")!=null)return ack("99","Invalid callback request");
        var protocol=protocols.getIfAvailable();if(protocol==null)return ack("99","Payment service unavailable");
        try{
            var verified=protocol.notification(request.getQueryString());
            // The proxy returns only after the transition transaction has committed.
            return switch(transitions.applyVerified(verified,PaymentTransitions.Source.IPN)){
                case APPLIED -> ack("00","Confirm success");
                case DUPLICATE -> ack("02","Already confirmed");
                case REFERENCE_NOT_FOUND -> ack("01","Order not found");
                case AMOUNT_MISMATCH -> ack("04","Invalid amount");
            };
        }catch(VnpayProtocol.Invalid error){return error.code()==VnpayProtocol.Error.SCHEMA_INVALID?ack("99","Invalid callback schema"):ack("97","Invalid signature or terminal");}
        catch(RuntimeException error){return ack("99","Payment processing unavailable");}
    }
    private static ResponseEntity<Map<String,String>> ack(String code,String message){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy","no-referrer").body(Map.of("RspCode",code,"Message",message));}
}

package thesis.webplatform.payment;

import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.*;
import thesis.webplatform.config.ApiResponses;

@RestController
public class PaymentAvailabilityController {
    private final ObjectProvider<PaymentAvailability> availability;
    private final ObjectProvider<thesis.webplatform.checkout.CheckoutPaymentGateway> gateway;
    @org.springframework.beans.factory.annotation.Autowired
    public PaymentAvailabilityController(ObjectProvider<PaymentAvailability> availability,
                                         ObjectProvider<thesis.webplatform.checkout.CheckoutPaymentGateway> gateway){
        this.availability=availability;this.gateway=gateway;
    }
    public PaymentAvailabilityController(ObjectProvider<PaymentAvailability> availability){this(availability,null);}
    @GetMapping("/api/payments/readiness")
    public ResponseEntity<Map<String,Object>> readiness(){
        var value=availability.getIfAvailable();
        var configured=gateway==null?null:gateway.getIfAvailable();
        boolean ready=(value!=null&&value.ready())||(value==null&&configured!=null);
        String mode=configured instanceof LocalDemoPaymentGateway?"LOCAL_DEMO":value!=null?"VNPAY_SANDBOX":"UNAVAILABLE";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponses.success(Map.of("ready",ready,"mode",mode)));
    }
}

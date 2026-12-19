package thesis.webplatform.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import thesis.webplatform.checkout.CheckoutPaymentGateway;

/** Local standalone payment gateway for offline/Docker demo without external VNPAY sandbox keys. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "thesis.payment.local-demo", havingValue = "true")
public class LocalDemoPaymentConfig {
    @Bean
    @ConditionalOnMissingBean(CheckoutPaymentGateway.class)
    LocalDemoPaymentGateway localDemoGateway() {
        return new LocalDemoPaymentGateway();
    }
}

package thesis.webplatform.payment;

import thesis.webplatform.checkout.CheckoutPaymentGateway;
import thesis.webplatform.checkout.CheckoutService;

/** Local checkout admission marker. Payment is confirmed by an authenticated demo action. */
public final class LocalDemoPaymentGateway implements CheckoutPaymentGateway {
    @Override public void requireConfigured() {}

    @Override
    public String paymentUrl(CheckoutService.OrderView order, String clientIp) {
        return null;
    }
}

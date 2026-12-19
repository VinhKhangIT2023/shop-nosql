ALTER TABLE payment_attempts
 DROP CHECK payment_attempts_chk_1,
 ADD CONSTRAINT ck_payment_attempts_provider_currency_amount
 CHECK(provider IN ('VNPAY_SANDBOX','LOCAL_DEMO') AND currency='VND' AND amount_vnd>0 AND amount_vnd<=9999999999);

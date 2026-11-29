package com.rumi.billing.domain.model;

/**
 * Who took a payment: the fake gateway of development and the demo, or Mercado Pago Checkout Pro.
 */
public enum PaymentProvider {
    FAKE,
    MERCADOPAGO
}

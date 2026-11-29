@US24
Feature: Online payment with Mercado Pago Checkout Pro
  As the administrator of a building
  I want to pay my subscription online (US24 Pago en línea de la suscripción)
  So that it is activated or renewed without paperwork, and my card is only seen by Mercado Pago

  Background:
    Given the administrator "Ana" is signed in through the gateway
    And the time is "2026-03-10T12:00:00Z"
    And "Ana" chose the plan "MONTHLY" for the building "Torre Lima"

  Scenario: The checkout charges the price of the plan and returns to the billing page of the building
    When "Ana" opens the checkout of the subscription
    Then the response status is 201
    And the checkout charges "199.00" PEN and returns to the billing page of the building "Torre Lima"

  Scenario: An approved payment activates the subscription for one month
    When "Ana" opens the checkout of the subscription
    And "Ana" comes back from the checkout and confirms the payment
    Then the response status is 200
    And the confirmation is "APPROVED" and the subscription is "ACTIVE" until "2026-04-10T12:00:00Z"
    And the response has no card data

  Scenario: The same payment confirmed twice renews the subscription once
    Given "Ana" paid the subscription through the checkout
    When "Ana" comes back from the checkout and confirms the payment
    Then the response status is 200
    And the confirmation is "APPROVED" and the subscription is "ACTIVE" until "2026-04-10T12:00:00Z"
    And the subscription has 1 payment

  Scenario: A second payment renews the subscription from its current expiry
    Given "Ana" paid the subscription through the checkout
    And 10 days have passed
    When "Ana" opens the checkout of the subscription
    And "Ana" comes back from the checkout and confirms the payment
    Then the response status is 200
    And the confirmation is "APPROVED" and the subscription is "ACTIVE" until "2026-05-10T12:00:00Z"

  Scenario: A payment rejected at the provider is recorded and the subscription stays pending
    When "Ana" opens the checkout of the subscription
    And "Ana" comes back with a payment "rejected" at the provider
    Then the response status is 200
    And the confirmation is "REJECTED" and the subscription is "PENDING_PAYMENT"
    And the subscription has 1 payment

  Scenario: A payment still pending at the provider is not stored
    When "Ana" opens the checkout of the subscription
    And "Ana" comes back with a payment "pending" at the provider
    Then the response status is 202
    And the confirmation is "PENDING" and the subscription is "PENDING_PAYMENT"
    And the subscription has 0 payments

  Scenario: Another administrator cannot pay the subscription
    Given the administrator "Rosa" is signed in through the gateway
    When "Rosa" opens the checkout of the subscription
    Then the response status is 404
    And the response is a problem detail with the message "The subscription does not exist."

  Scenario: Paying an expired subscription reactivates it from now
    Given "Ana" paid the subscription through the checkout
    And 40 days have passed
    When "Ana" opens the checkout of the subscription
    And "Ana" comes back from the checkout and confirms the payment
    Then the response status is 200
    And the confirmation is "APPROVED" and the subscription is "ACTIVE" until "2026-05-19T12:00:00Z"

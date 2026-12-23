import test from 'node:test';
import assert from 'node:assert/strict';
import { PaymentContractError, validatePurchasePayment } from './purchase-contract.js';

const order = { id: 8127, status: 'PENDING_PAYMENT' };
const preview = { totalAmountCents: 25600 };
const payment = {
  result: 'SUCCESS',
  amountCents: 25600,
  order: { id: 8127, status: 'PAID' },
};

function rejectsWith(mutate, code) {
  const candidate = structuredClone(payment);
  mutate(candidate);
  assert.throws(
    () => validatePurchasePayment(candidate, order, preview),
    (error) => error instanceof PaymentContractError && error.code === code,
  );
}

test('accepts a successful payment for the quoted order and amount', () => {
  assert.equal(validatePurchasePayment(payment, order, preview), payment);
});

test('rejects an HTTP 200 body that reports a failed payment', () => {
  rejectsWith((candidate) => { candidate.result = 'FAILED'; }, 'PAYMENT_RESULT_NOT_SUCCESS');
});

test('rejects a payment attached to another order', () => {
  rejectsWith((candidate) => { candidate.order.id = 8128; }, 'ORDER_ID_MISMATCH');
});

test('rejects missing or malformed order identifiers even when both sides match', () => {
  const candidate = structuredClone(payment);
  candidate.order.id = undefined;
  assert.throws(
    () => validatePurchasePayment(candidate, { id: undefined }, preview),
    (error) => error instanceof PaymentContractError && error.code === 'ORDER_ID_MISMATCH',
  );
});

test('rejects a paid result whose order is not paid', () => {
  rejectsWith((candidate) => { candidate.order.status = 'PENDING_PAYMENT'; }, 'ORDER_STATUS_NOT_PAID');
});

test('rejects an amount that differs from the quote', () => {
  rejectsWith((candidate) => { candidate.amountCents -= 1; }, 'PAYMENT_AMOUNT_MISMATCH');
});

test('rejects an unsafe or non-numeric amount', () => {
  rejectsWith((candidate) => { candidate.amountCents = '25600'; }, 'PAYMENT_AMOUNT_MISMATCH');
  rejectsWith((candidate) => { candidate.amountCents = Number.MAX_SAFE_INTEGER + 1; }, 'PAYMENT_AMOUNT_MISMATCH');
});

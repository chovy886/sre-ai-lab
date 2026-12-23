export class PaymentContractError extends Error {
  constructor(stage, code) {
    super(`${stage}: code=${code}`);
    this.name = 'PaymentContractError';
    this.stage = stage;
    this.status = 200;
    this.code = code;
  }
}

export function validatePurchasePayment(payment, order, preview) {
  if (!payment || typeof payment !== 'object') {
    throw new PaymentContractError('payment_contract', 'INVALID_PAYMENT_BODY');
  }
  if (payment.result !== 'SUCCESS') {
    throw new PaymentContractError('payment_result', 'PAYMENT_RESULT_NOT_SUCCESS');
  }
  if (!payment.order || typeof payment.order !== 'object') {
    throw new PaymentContractError('payment_order', 'MISSING_ORDER');
  }
  const paymentOrderId = canonicalOrderId(payment.order.id);
  const submittedOrderId = canonicalOrderId(order.id);
  if (!paymentOrderId || !submittedOrderId || paymentOrderId !== submittedOrderId) {
    throw new PaymentContractError('payment_order', 'ORDER_ID_MISMATCH');
  }
  if (payment.order.status !== 'PAID') {
    throw new PaymentContractError('payment_status', 'ORDER_STATUS_NOT_PAID');
  }
  if (!Number.isSafeInteger(preview.totalAmountCents)
      || !Number.isSafeInteger(payment.amountCents)
      || payment.amountCents !== preview.totalAmountCents) {
    throw new PaymentContractError('payment_amount', 'PAYMENT_AMOUNT_MISMATCH');
  }
  return payment;
}

function canonicalOrderId(value) {
  if (typeof value === 'number') {
    return Number.isSafeInteger(value) && value > 0 ? String(value) : null;
  }
  return typeof value === 'string' && /^[1-9][0-9]*$/.test(value) ? value : null;
}

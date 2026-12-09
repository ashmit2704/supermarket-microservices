const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });

export function paise(value: string | number): bigint {
  const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(String(value));
  if (!match) throw new Error('Enter an INR amount with up to two decimal places.');
  const [, rupees, fraction = ''] = match;
  return BigInt(rupees) * 100n + BigInt(fraction.padEnd(2, '0'));
}

export function decimalInr(amount: bigint): string {
  return `${amount / 100n}.${(amount % 100n).toString().padStart(2, '0')}`;
}

export function formatInr(amount: bigint): string {
  const fraction = (amount % 100n).toString().padStart(2, '0');
  return inr.formatToParts(amount / 100n)
    .map(part => part.type === 'fraction' ? fraction : part.value)
    .join('');
}

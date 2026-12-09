export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
}

export interface Product {
  id: number;
  sku: string;
  name: string;
  category: string;
  unitPrice: number;
  currency: 'INR';
  isActive: boolean;
}

export interface ProductInput {
  sku: string;
  name: string;
  category: string;
  unitPrice: string;
}

export interface Stock {
  productId: number;
  sku: string;
  availableQuantity: number;
  version: number;
}

export interface StockInput {
  productId: number;
  sku: string;
  availableQuantity: number;
  version?: number;
}

export interface CartItem {
  productId: number;
  quantity: number;
}

export interface Cart {
  customerId: string;
  items: CartItem[];
}

export interface Receipt {
  orderNumber: string;
  createdAt: string;
  totalInr: number;
  lines: {
    sku: string;
    name: string;
    quantity: number;
    unitPriceInr: number;
    lineTotalInr: number;
  }[];
}

# Ví dụ (dùng để thử scripts/check_consistency.py)

```mermaid
classDiagram
    class OrderView {
        +showResult(msg: String) void
    }
    class OrderService {
        -repo: OrderRepository
        +createOrder(cartId: String) OrderDTO
        +checkStock(cartId: String) Boolean
    }
    class Order {
        -id: String
        +total
        status: String
        +save() void
    }
    OrderView --> OrderService
    OrderService --> Order
```

```mermaid
sequenceDiagram
    actor KH as Khách hàng
    participant UI as OrderView
    participant C as OrderService
    participant E as Order
    participant P as PaymentGateway
    KH->>UI: Chọn thanh toán
    UI->>C: createOrder(cartId)
    C->>C: checkStock(cartId)
    C->>E: persist(order)
    E-->>C: return Order
    C->>P: charge(amount)
    C-->>UI: kết quả
    UI-->>KH:
```

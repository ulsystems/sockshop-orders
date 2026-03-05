---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T04:35:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-user"
    - "https://github.com/ulsystems/sockshop-payment"
    - "https://github.com/ulsystems/sockshop-shipping"
    - "https://github.com/ulsystems/sockshop-carts"
project:
  name: "sockshop-orders"
  language: "mixed (java, go)"
  framework: "spring-boot, go-kit"
domains:
  - "ordering"
  - "customer"
  - "payment-and-shipping"
---

# Domain Knowledge Index

> このドキュメントはコードベースから自動抽出されたドメイン知識です。
> 最終更新: 2026-03-05T04:35:00Z
> 外部サービス調査に基づくブラッシュアップ版

## ドメイン全体像

sockshop-orders は、マイクロサービスデモアプリケーション「Sock Shop」の **注文サービス** である。靴下のECサイトにおいて、顧客からの注文を受け付け、決済・配送の連携を行い、注文情報をMongoDBに永続化する役割を担う。

本サービスは Spring Boot (1.4.4) + Spring Data REST で構築されており、以下の外部マイクロサービスと連携する:

- **User サービス** (Go / go-kit): 顧客情報・住所・カード情報の管理。HAL+JSON形式でレスポンスを返す。MongoDB（`users` DB）に `customers`, `addresses`, `cards` コレクションを持つ
- **Cart サービス** (Java / Spring Boot): カート内アイテムの管理。MongoDB に `cart`, `item` を保持し、アイテムの追加・削除・数量変更・カートマージを提供する
- **Payment サービス** (Go / go-kit): 決済認可の実行。合計金額が上限値（デフォルト105）以下であれば認可する。サーキットブレーカー（Handy Breaker）を実装
- **Shipping サービス** (Java / Spring Boot): 配送の手配。RabbitMQ キュー（`shipping-task`）にメッセージを投入して非同期に配送処理を実行する

注文作成時には、これらの外部サービスへの非同期HTTP呼び出しを行い、決済が承認された場合にのみ注文を確定・保存する。

## サービスアーキテクチャ概観

```mermaid
graph LR
    Client[クライアント] -->|POST /orders| Orders[Orders Service<br/>Java/Spring Boot<br/>:8082]
    Orders -->|GET /customers/{id}| User[User Service<br/>Go/go-kit<br/>:8084]
    Orders -->|GET /addresses/{id}| User
    Orders -->|GET /cards/{id}| User
    Orders -->|GET /carts/{id}/items| Cart[Cart Service<br/>Java/Spring Boot<br/>:8081]
    Orders -->|POST /paymentAuth| Payment[Payment Service<br/>Go/go-kit<br/>:8080]
    Orders -->|POST /shipping| Shipping[Shipping Service<br/>Java/Spring Boot<br/>:8080]
    Orders --- MongoDB_Orders[(MongoDB<br/>orders DB)]
    User --- MongoDB_User[(MongoDB<br/>users DB)]
    Cart --- MongoDB_Cart[(MongoDB<br/>carts DB)]
    Shipping --- RabbitMQ[[RabbitMQ<br/>shipping-task queue]]
```

## 注文作成シーケンス図

```mermaid
sequenceDiagram
    participant C as Client
    participant O as Orders Service
    participant U as User Service
    participant CA as Cart Service
    participant P as Payment Service
    participant S as Shipping Service

    C->>O: POST /orders {customer, address, card, items URIs}
    O->>O: バリデーション (4項目非null)

    par 非同期情報取得 (タイムアウト: 5秒)
        O->>U: GET /customers/{id} (HAL+JSON)
        U-->>O: Customer (firstName, lastName, username, _links)
        O->>U: GET /addresses/{id} (HAL+JSON)
        U-->>O: Address (number, street, city, postcode, country)
        O->>U: GET /cards/{id} (HAL+JSON)
        U-->>O: Card (longNum, expires, ccv)
        O->>CA: GET /carts/{customerId}/items (JSON)
        CA-->>O: List<Item> (itemId, quantity, unitPrice)
    end

    O->>O: 合計金額算出 (商品合計 + 送料 4.99)
    O->>P: POST /paymentAuth {address, card, customer, amount}

    alt amount <= 105 (デフォルト上限)
        P-->>O: {authorised: true, message: "Payment authorised"}
    else amount > 105
        P-->>O: {authorised: false, message: "Payment declined: amount exceeds 105.00"}
        O-->>C: HTTP 406 PaymentDeclinedException
    end

    O->>O: Customer HATEOASリンクから顧客IDを抽出
    O->>S: POST /shipping {id: UUID, name: customerId}
    S->>S: RabbitMQ "shipping-task" キューに投入
    S-->>O: Shipment {id, name}

    O->>O: CustomerOrder 構築・MongoDB保存
    O-->>C: HTTP 201 CustomerOrder
```

## サブドメイン一覧

| サブドメイン | 概要 | 主要エンティティ | 外部サービス |
|-------------|------|-----------------|-------------|
| 注文 (Ordering) | 注文の作成・永続化・検索を管理するコアドメイン | CustomerOrder, Item, Cart | - |
| 顧客 (Customer) | 顧客情報、住所、決済カード情報を表現する | Customer, Address, Card | User Service (Go) |
| 決済・配送 (Payment & Shipping) | 外部の決済・配送サービスとの連携を担う | PaymentRequest, PaymentResponse, Shipment | Payment Service (Go), Shipping Service (Java) |

## DDD分類

| クラス名 | DDD分類 | 理由 |
|---------|---------|------|
| CustomerOrder | 集約ルート (Aggregate Root) | 注文に関する全情報を集約し、一貫性境界を形成する |
| Item | エンティティ (Entity) | 独自のIDを持ち、注文明細として識別される |
| Customer | 値オブジェクト (Value Object)※ | 本サービスでは外部から取得したスナップショットとして埋め込まれる |
| Address | 値オブジェクト (Value Object) | 注文内に埋め込まれ、住所データのスナップショットとして機能する |
| Card | 値オブジェクト (Value Object) | 注文内に埋め込まれ、カードデータのスナップショットとして機能する |
| Shipment | 値オブジェクト (Value Object) | 配送サービスから返却された情報を保持するだけの不変オブジェクト |
| PaymentRequest | 値オブジェクト (Value Object) | 決済リクエストのデータ転送オブジェクト |
| PaymentResponse | 値オブジェクト (Value Object) | 決済レスポンスのデータ転送オブジェクト |
| NewOrderResource | リソース (Resource) | API入力のデータ転送オブジェクト（URIの集合） |

※ Customer は外部 User サービスではエンティティだが、本サービス内では注文時点のスナップショットとして値オブジェクト的に扱われる

## 詳細ドキュメント

- [用語集](./glossary.md)
- ドメイン詳細
  - [注文 (Ordering)](./domains/ordering.md)
  - [顧客 (Customer)](./domains/customer.md)
  - [決済・配送 (Payment & Shipping)](./domains/payment-and-shipping.md)

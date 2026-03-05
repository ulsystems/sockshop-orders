---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T05:15:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-user"
    - "https://github.com/ulsystems/sockshop-carts"
    - "https://github.com/ulsystems/sockshop-payment"
    - "https://github.com/ulsystems/sockshop-shipping"
project:
  name: "sockshop-orders"
  language: "java"
  framework: "spring-boot"
domains:
  - "ordering"
  - "customer"
  - "fulfillment"
---

# Domain Knowledge Index

> このドキュメントはコードベースから自動抽出されたドメイン知識です。
> 最終更新: 2026-03-05T05:15:00Z

## ドメイン全体像

sockshop-orders は、靴下のオンラインショップ「Sock Shop」における**注文処理マイクロサービス**である。顧客がカートに入れた商品の注文を受け付け、決済サービスで支払いを承認し、配送サービスに出荷を依頼し、注文情報をMongoDBに永続化する。Weaveworks社のマイクロサービスデモアプリケーションの一部として構成されている。

主な責務:
- 注文の作成・永続化
- 外部サービス（顧客情報、カート、決済、配送）のオーケストレーション
- 注文一覧・検索の提供（Spring Data RESTによる自動エンドポイント）

### アーキテクチャ概要

- **バックエンド**: Java 8 / Spring Boot 1.x / MongoDB
- **ビルドツール**: Maven
- **通信**: REST (HTTP/JSON, HAL+JSON)
- **非同期処理**: Spring `@Async` によるサービス呼び出しの並列化
- **モニタリング**: Prometheus (メトリクス), Zipkin (分散トレーシング)
- **外部サービス**:
  - **user** (Go / go-kit) -- 顧客情報・住所・カード情報の取得
  - **carts** (Java / Spring Boot) -- カート内商品一覧の取得
  - **payment** (Go / go-kit) -- 支払い承認
  - **shipping** (Java / Spring Boot + RabbitMQ) -- 配送依頼

### サービスアーキテクチャ図

```mermaid
graph TB
    Client[フロントエンド / APIクライアント]
    Orders[orders<br/>Java / Spring Boot<br/>:8082]
    User[user<br/>Go / go-kit<br/>:8084]
    Carts[carts<br/>Java / Spring Boot<br/>:8081]
    Payment[payment<br/>Go / go-kit<br/>:8080]
    Shipping[shipping<br/>Java / Spring Boot<br/>:8080]
    OrdersDB[(orders-db<br/>MongoDB)]
    UserDB[(user-db<br/>MongoDB)]
    CartsDB[(carts-db<br/>MongoDB)]
    RabbitMQ[(RabbitMQ<br/>shipping-task queue)]
    Zipkin[Zipkin<br/>分散トレーシング]

    Client -->|POST /orders<br/>GET /orders| Orders
    Orders -->|GET /customers/{id}| User
    Orders -->|GET /addresses/{id}| User
    Orders -->|GET /cards/{id}| User
    Orders -->|GET /carts/{id}/items| Carts
    Orders -->|POST /paymentAuth| Payment
    Orders -->|POST /shipping| Shipping
    Orders --> OrdersDB
    User --> UserDB
    Carts --> CartsDB
    Shipping --> RabbitMQ
    Orders -.->|トレース送信| Zipkin
```

### 主要業務フロー

```mermaid
sequenceDiagram
    participant C as クライアント
    participant O as orders
    participant U as user
    participant CA as carts
    participant P as payment
    participant S as shipping
    participant DB as orders-db

    C->>O: POST /orders<br/>{customer, address, card, items}
    Note over O: URI形式でリソースを受け取る

    par 並列取得 (@Async)
        O->>U: GET {address_uri}
        U-->>O: Address (HAL+JSON)
        O->>U: GET {customer_uri}
        U-->>O: Customer (HAL+JSON)
        O->>U: GET {card_uri}
        U-->>O: Card (HAL+JSON)
        O->>CA: GET {items_uri}
        CA-->>O: List<Item> (JSON)
    end

    Note over O: 合計金額を計算<br/>(商品合計 + 送料 4.99)

    O->>P: POST /paymentAuth<br/>{address, card, customer, amount}
    P-->>O: {authorised, message}

    alt 支払い承認
        O->>S: POST /shipping<br/>{id: customerId, name: ""}
        S-->>O: Shipment {id, name}
        O->>DB: 注文を保存
        DB-->>O: 保存済み注文
        O-->>C: 201 Created<br/>CustomerOrder
    else 支払い拒否
        O-->>C: 406 Not Acceptable<br/>PaymentDeclinedException
    end
```

## アクター一覧

| アクター | 説明 | 主な操作 |
|---------|------|---------|
| フロントエンド (Sock Shop UI) | Webブラウザ上のSPAフロントエンド。ユーザーの操作を受けてAPIを呼び出す | 注文作成、注文一覧表示、顧客別注文検索 |
| 内部マイクロサービス | 他のマイクロサービスからの呼び出し（サービスメッシュ経由など） | 注文情報の参照 |
| 運用管理者 | システムの監視・運用を行う管理者 | ヘルスチェック確認、メトリクス監視 |

> **注意**: このサービスには認証・認可の仕組みが実装されていない。全てのエンドポイントは認証なしでアクセス可能である。ユーザーの認証はフロントエンド層またはAPIゲートウェイで処理される想定。

## サブドメイン一覧

| サブドメイン | 概要 | 主要エンティティ |
|-------------|------|-----------------|
| [注文 (Ordering)](./domains/ordering.md) | 注文の作成・永続化・検索を担うコアドメイン。外部サービスのオーケストレーションを含む | CustomerOrder, NewOrderResource |
| [顧客 (Customer)](./domains/customer.md) | 顧客情報、住所、カード情報を表現する。データ元はuserサービス | Customer, Address, Card |
| [フルフィルメント (Fulfillment)](./domains/fulfillment.md) | カート商品情報と配送情報を管理する。データ元はcarts/shippingサービス | Cart, Item, Shipment |

## DDD分類

| クラス名 | DDD分類 | 理由 |
|---------|---------|------|
| CustomerOrder | 集約ルート | `@Id`を持ち、MongoDBに永続化される。Customer, Address, Card, Item, Shipmentを内包する注文の集約ルート。CustomerOrderRepositoryがリポジトリインターフェース |
| Customer | エンティティ | `@Id`を持つ。ユーザーサービスから取得され、注文に埋め込まれる。独自のライフサイクルを持つが、ordersサービス内では参照コピー |
| Address | 値オブジェクト | `@Id`を持つがordersサービス内では独立して管理されない。CustomerOrderに埋め込まれる住所情報 |
| Card | 値オブジェクト | `@Id`を持つがordersサービス内では独立して管理されない。CustomerOrderに埋め込まれるカード情報 |
| Item | 値オブジェクト | `@Id`を持つが注文内で独立した永続化はされない。カートから取得された商品明細 |
| Cart | エンティティ | `@Id`を持ちItemのコレクションを管理する。cartsサービスが管理元だが、ordersサービスにもエンティティ定義が存在 |
| Shipment | 値オブジェクト | UUID形式のidを持つがordersサービス内では独立管理されない。shippingサービスから返される配送情報 |
| HealthCheck | リソース | ヘルスチェック応答用のDTO。ドメインモデルではなく運用向けの情報表現 |
| PaymentRequest (values) | 値オブジェクト | paymentサービスへのリクエストボディ。Address, Card, Customer, amountを持つ |
| PaymentResponse (values) | 値オブジェクト | paymentサービスからのレスポンスボディ。authorised, messageを持つ |
| NewOrderResource | リソース | 注文作成リクエストのDTO。customer, address, card, itemsの各URIを受け取る |

## SDLC向けドメイン知識充足度

| SDLC工程 | 項目 | 状態 | 備考 |
|----------|------|------|------|
| 要件定義 | ユースケース網羅性 | △ 部分的 | 注文作成・一覧・検索は抽出済み。注文キャンセル・変更は未実装 |
| 要件定義 | ビジネスルール列挙 | △ 部分的 | 送料固定4.99、決済承認必須は抽出済み。上限金額はpaymentサービス側で管理（declineOverAmount） |
| 要件定義 | 非機能要件 | △ 部分的 | HTTPタイムアウト5秒、MongoDB接続タイムアウト10秒は抽出済み。SLA等は未定義 |
| 設計 | 集約境界の明確さ | ✓ 抽出済み | CustomerOrderが集約ルート。関連エンティティは全て埋め込み |
| 設計 | API契約 | ✓ 抽出済み | Swagger仕様あり（api-spec/orders.json）。HAL+JSONレスポンス |
| 設計 | サービス間相互作用図 | ✓ 抽出済み | 本ドキュメントのシーケンス図参照 |
| コーディング | 例外処理パターン | △ 部分的 | TimeoutException, PaymentDeclinedException, InvalidOrderExceptionは抽出済み。リトライ機構なし |
| コーディング | バリデーション実装 | △ 部分的 | nullチェックのみ。@URLアノテーションはあるが実際のバリデーション実行は未確認 |
| 結合テスト | 正常・例外シナリオ | ✗ 未抽出 | テストコードはPojo構造テストのみ。結合テストシナリオは外部のPythonスクリプト |
| 結合テスト | 外部サービスタイムアウト・SLA | △ 部分的 | タイムアウト5秒は設定あり。SLAは未定義 |

### 設計と実装の乖離 (Gap)

| Gap | 内容 | 影響範囲 | 重要度 |
|-----|------|---------|--------|
| resources vs values パッケージの重複 | `resources.PaymentRequest/PaymentResponse` と `values.PaymentRequest/PaymentResponse` が共存。controllersは `values` パッケージを使用し、`resources` パッケージのPayment系クラスは未使用 | コードの可読性・保守性 | 低 |
| Cart エンティティの未使用 | `entities.Cart` が定義されているが、OrdersControllerでは直接使用されていない。カート情報はItem一覧としてのみ取得 | 不要コードの存在 | 低 |
| @URL バリデーション未実行 | NewOrderResource の URI フィールドに `@URL` アノテーションがあるが、Controller側で `@Valid` が付与されていないためバリデーションが実行されない | 不正なURIの受け入れ | 中 |

## 詳細ドキュメント

- [用語集](./glossary.md)
- ドメイン詳細
  - [注文 (Ordering)](./domains/ordering.md)
  - [顧客 (Customer)](./domains/customer.md)
  - [フルフィルメント (Fulfillment)](./domains/fulfillment.md)

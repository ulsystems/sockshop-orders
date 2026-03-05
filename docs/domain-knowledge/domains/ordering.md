---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T05:15:00Z"
  extractor: "devin"
project:
  name: "sockshop-orders"
  language: "java"
  framework: "spring-boot"
domains:
  - "ordering"
---

# 注文 (Ordering)

## 概要

注文ドメインは sockshop-orders サービスのコアドメインであり、注文の作成・永続化・検索を担う。注文作成時には、外部マイクロサービス（user, carts, payment, shipping）をオーケストレーションし、一連の注文処理を完了させる。

主な処理フロー:
1. クライアントからURIベースの注文リクエストを受け取る
2. 顧客情報・住所・カード・カート商品を並列で非同期取得
3. 合計金額を計算（商品合計 + 送料 4.99）
4. 決済サービスで支払い承認を取得
5. 配送サービスに出荷を依頼
6. 注文をMongoDBに永続化して返却

## ユースケース一覧

| ユースケース | アクター | 概要 | 対応API/画面 |
|-------------|---------|------|-------------|
| 注文を作成する | フロントエンド | カートの商品を注文し、決済・配送を経て注文を確定する | POST /orders |
| 注文一覧を取得する | フロントエンド | 全注文の一覧をページネーション付きで取得する | GET /orders |
| 注文詳細を取得する | フロントエンド | 特定の注文IDで注文詳細を取得する | GET /orders/{id} |
| 顧客別注文を検索する | フロントエンド | 顧客IDで注文を検索する | GET /orders/search/customerId?custId={id} |
| ヘルスチェックを実行する | 運用管理者 | サービスとDBの稼働状態を確認する | GET /health |

## エンティティ

### CustomerOrder

**説明**: 注文の集約ルート。顧客が行った一つの注文を表現し、関連する全ての情報（顧客、住所、カード、商品明細、配送、合計金額）を内包する。MongoDBの `customerOrder` コレクションに永続化される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 注文の一意識別子 | `@Id` MongoDB自動生成 |
| customerId | String | 注文した顧客のID | userサービスのリソースURIから抽出 |
| customer | Customer | 顧客情報（埋め込み） | 注文作成時に必須 |
| address | Address | 配送先住所（埋め込み） | 注文作成時に必須 |
| card | Card | 支払いカード情報（埋め込み） | 注文作成時に必須 |
| items | Collection\<Item\> | 注文商品明細のコレクション | 注文作成時に必須 |
| shipment | Shipment | 配送情報（埋め込み） | shippingサービスから取得 |
| date | Date | 注文日時 | デフォルト: 現在時刻 |
| total | float | 合計金額 | 商品合計 + 送料(4.99) |

#### 関係性

```mermaid
erDiagram
    CustomerOrder ||--|| Customer : "has one"
    CustomerOrder ||--|| Address : "ships to"
    CustomerOrder ||--|| Card : "pays with"
    CustomerOrder ||--|{ Item : "contains"
    CustomerOrder ||--o| Shipment : "shipped by"
    Customer ||--|{ Address : "has many (in user service)"
    Customer ||--|{ Card : "has many (in user service)"

    CustomerOrder {
        String id PK
        String customerId
        Date date
        float total
    }
    Customer {
        String id PK
        String firstName
        String lastName
        String username
    }
    Address {
        String id PK
        String number
        String street
        String city
        String postcode
        String country
    }
    Card {
        String id PK
        String longNum
        String expires
        String ccv
    }
    Item {
        String id PK
        String itemId
        int quantity
        float unitPrice
    }
    Shipment {
        String id PK
        String name
    }
```

#### ビジネスルール

- **必須フィールド検証**: 注文作成時に customer, address, card, items の全てが必須。いずれかがnullの場合、`InvalidOrderException`（406 Not Acceptable）をスローする
- **合計金額計算**: `合計金額 = Σ(quantity × unitPrice) + 送料(4.99)`。送料は固定値でハードコードされている
- **決済承認必須**: paymentサービスから `authorised=true` のレスポンスを得なければ注文は確定しない。`authorised=false` または応答なしの場合は `PaymentDeclinedException`（406 Not Acceptable）をスローする
- **決済レスポンスnullチェック**: paymentサービスのレスポンスがnullの場合、"Unable to parse authorisation packet" メッセージでPaymentDeclinedExceptionをスローする
- **タイムアウト制御**: 外部サービス呼び出しは `http.timeout`（デフォルト5秒）以内に完了しなければ `TimeoutException` → `IllegalStateException` をスローする
- **注文IDの自動生成**: MongoDBが注文IDを自動生成する（アプリケーション側では null を設定）
- **注文日時の自動設定**: 注文作成時に `Calendar.getInstance().getTime()` で現在時刻が設定される

### NewOrderResource

**説明**: 注文作成リクエストのDTO。各フィールドはリソースのURIを指定する形式で、サービス間のリソース参照パターンを実現する。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| customer | URI | 顧客リソースのURI | `@URL` (例: `http://user/customers/{id}`) |
| address | URI | 住所リソースのURI | `@URL` (例: `http://user/addresses/{id}`) |
| card | URI | カードリソースのURI | `@URL` (例: `http://user/cards/{id}`) |
| items | URI | カート商品一覧のURI | `@URL` (例: `http://carts/{id}/items`) |

#### ビジネスルール

- 全フィールドがpublicアクセスで、`@URL`アノテーションによるバリデーションが定義されているが、Controller側で `@Valid` が付与されていないため**実際にはバリデーションが実行されない**（Gap）

### PaymentRequest (values パッケージ)

**説明**: paymentサービスの `/paymentAuth` エンドポイントに送信するリクエストボディ。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| address | Address | 配送先住所 | - |
| card | Card | 支払いカード情報 | - |
| customer | Customer | 顧客情報 | - |
| amount | float | 支払い金額 | paymentサービス側: 0以下はエラー、上限超過は拒否 |

### PaymentResponse (values パッケージ)

**説明**: paymentサービスからの決済承認レスポンス。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| authorised | boolean | 支払い承認フラグ | デフォルト: false |
| message | String | 承認/拒否メッセージ | "Payment authorised" or "Payment declined: amount exceeds {上限}" |

## APIエンドポイント

| メソッド | パス | 説明 | レスポンス形式 |
|---------|------|------|-------------|
| POST | /orders | 新規注文を作成する。リクエストボディにcustomer, address, card, itemsのURIを指定 | 201 Created (CustomerOrder) / 406 Not Acceptable |
| GET | /orders | 全注文の一覧を取得する（Spring Data REST自動生成、ページネーション対応） | 200 OK (HAL+JSON, `_embedded.customerOrders[]`) |
| GET | /orders/{id} | 指定IDの注文詳細を取得する（Spring Data REST自動生成） | 200 OK (HAL+JSON) |
| GET | /orders/search/customerId?custId={id} | 顧客IDで注文を検索する | 200 OK (HAL+JSON) |
| GET | /health | サービスとDBの稼働状態を返す | 200 OK (`{health: [{service, status, date}]}`) |

> **注意**: GET /orders, GET /orders/{id} は `@RepositoryRestResource` により Spring Data REST が自動生成するエンドポイントである。OrdersController には POST /orders のみが明示的に実装されている。

## ドメインルール

### 注文作成の前提条件
1. userサービスから顧客情報・住所・カード情報が取得可能であること
2. cartsサービスからカート商品一覧が取得可能であること
3. paymentサービスが支払いを承認すること
4. shippingサービスが配送を受け付けること

### 金額計算ルール
- 商品合計 = 各商品の `quantity × unitPrice` の合計
- 送料 = 固定 4.99（通貨単位はコード上未定義、実質的にドルまたはポンド想定）
- 注文合計 = 商品合計 + 送料

### 外部サービス依存
- 全外部サービス呼び出しは `@Async` により並列実行される
- `Future.get(timeout, TimeUnit.SECONDS)` でタイムアウト制御
- リトライ機構は実装されていない（一度失敗するとエラー応答）
- サーキットブレーカーは未実装（paymentサービス側にはgo-kitのcircuit breakerが存在）

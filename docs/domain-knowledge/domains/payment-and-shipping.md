---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T04:35:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-payment"
    - "https://github.com/ulsystems/sockshop-shipping"
project:
  name: "sockshop-orders"
  language: "mixed (java, go)"
  framework: "spring-boot, go-kit"
domains:
  - "payment-and-shipping"
---

# 決済・配送 (Payment & Shipping)

## 概要

決済・配送ドメインは、注文確定プロセスにおける外部サービスとの連携を担うサブドメインである。注文サービスは自身では決済処理や配送手配を行わず、それぞれ Payment サービスと Shipping サービスに委譲する。

処理フロー:
1. **決済認可**: 注文の合計金額を Payment サービスへ送信し、認可を得る（金額のみで判定、上限デフォルト 105）
2. **配送手配**: 決済が承認された場合、顧客IDを Shipping サービスへ送信し、RabbitMQ キューに配送タスクが投入される

## Payment サービスの詳細（外部サービス）

Payment サービスは Go 言語で実装されたステートレスなマイクロサービスで、go-kit フレームワークを使用している。

### 技術スタック

| 項目 | 詳細 |
|------|------|
| 言語 | Go |
| フレームワーク | go-kit |
| データベース | なし（ステートレス） |
| 分散トレーシング | OpenTracing (Zipkin) |
| メトリクス | Prometheus |
| フォールトトレランス | サーキットブレーカー (streadway/handy/breaker) |
| デフォルトポート | 8080 |

### 認可ロジック

決済サービスの認可判定は**金額のみ**に基づくシンプルなルールである:

```
if amount <= 0:
    → エラー: ErrInvalidPaymentAmount
if amount <= declineOverAmount (デフォルト: 105):
    → 認可: {authorised: true, message: "Payment authorised"}
if amount > declineOverAmount:
    → 拒否: {authorised: false, message: "Payment declined: amount exceeds {上限値}"}
```

- `declineOverAmount` は起動パラメータ `-decline` で設定可能（デフォルト: 105）
- PaymentRequest に含まれる `address`, `card`, `customer` は**決済サービス側では一切使用されない**
- 実質的に金額チェックのみのバリデーターとして機能する

### サーキットブレーカー

- `streadway/handy/breaker` パッケージを使用
- 閾値: 0.2（エラー率 20% でブレーカーが OPEN になる）
- `/paymentAuth` と `/health` の両エンドポイントに適用
- OPEN 状態では即座にエラーが返却される

### API エンドポイント

| メソッド | パス | 説明 |
|---------|------|------|
| POST | `/paymentAuth` | 決済認可リクエスト。`{amount: float32}` を受け付ける |
| GET | `/health` | ヘルスチェック |

### エラーレスポンス

| エラー | 条件 | HTTPステータス |
|--------|------|---------------|
| ErrInvalidPaymentAmount | amount <= 0 | 500 |
| Payment declined | amount > declineOverAmount | 200（authorised: false） |
| Circuit breaker open | 連続エラー率 >= 20% | 500 |

### ミドルウェア構成

```
リクエスト → CircuitBreaker → OpenTracing → LoggingMiddleware → Service
```

## Shipping サービスの詳細（外部サービス）

Shipping サービスは Java / Spring Boot で実装されたマイクロサービスで、RabbitMQ を使用したメッセージ駆動アーキテクチャを採用している。

### 技術スタック

| 項目 | 詳細 |
|------|------|
| 言語 | Java |
| フレームワーク | Spring Boot |
| メッセージブローカー | RabbitMQ (Spring AMQP) |
| データベース | なし（ステートレス、メッセージキューに委譲） |
| メッセージ形式 | Jackson2JsonMessageConverter |
| デフォルトポート | 8080 |

### RabbitMQ 構成

| 項目 | 値 |
|------|-----|
| キュー名 | `shipping-task` |
| Exchange名 | `shipping-task-exchange` |
| Exchange種別 | TopicExchange |
| ルーティングキー | `shipping-task` |
| キュー永続性 | false（非永続） |
| 接続タイムアウト | 5000ms |
| クローズタイムアウト | 5000ms |
| ユーザー名 | guest |
| パスワード | guest |

### API エンドポイント

| メソッド | パス | 説明 |
|---------|------|------|
| POST | `/shipping` | 配送リクエスト。Shipment オブジェクトを受け付け、RabbitMQ キューに投入後、同じ Shipment を返却する |
| GET | `/health` | ヘルスチェック。RabbitMQ 接続状態を返却する |

### Graceful Degradation パターン

Shipping サービスでは RabbitMQ への投入が失敗した場合でも、例外をキャッチして正常レスポンスを返却する:

```java
try {
    rabbitTemplate.convertAndSend("shipping-task-exchange", "shipping-task", shipment);
} catch (Exception e) {
    LOG.error("Unable to add to queue (accepting anyway).", e);
}
```

**注意**: これはアンチパターンの可能性がある。メッセージキューへの投入失敗時にも配送が成功したかのようにレスポンスが返却されるため、データ不整合が発生しうる。

## エンティティ

### PaymentRequest （値オブジェクト）

**説明**: 決済サービスへの認可リクエストを表す値オブジェクト。注文に関連する住所、カード、顧客情報と注文合計金額を含む。`values` パッケージと `resources` パッケージに同一の定義が存在する（コントローラでは `values.PaymentRequest` を使用）。

**重要**: 決済サービスは `amount` フィールドのみを使用して認可判定を行う。`address`, `card`, `customer` は決済サービス側で無視される。

#### 属性

| 属性名 | 型 | 説明 | 制約 | 決済サービスでの利用 |
|--------|-----|------|------|-------------------|
| address | Address | 顧客の住所情報 | - | **未使用** |
| card | Card | 決済カード情報 | - | **未使用** |
| customer | Customer | 顧客情報 | - | **未使用** |
| amount | float | 決済金額（注文合計） | - | 認可判定に使用（唯一） |

#### ビジネスルール

- PaymentRequest は注文合計金額の算出後に構築される
- 決済サービスのエンドポイント (`/paymentAuth`) へ POST で送信される
- 決済サービスは `amount` のみで判定: `0 < amount <= 105` (デフォルト) で認可

### PaymentResponse （値オブジェクト）

**説明**: 決済サービスからの応答を表す値オブジェクト。決済の認可結果とメッセージを含む。`values` パッケージと `resources` パッケージに同一の定義が存在する。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| authorised | boolean | 決済認可結果 | デフォルト: false |
| message | String | 決済結果のメッセージ | - |

#### ビジネスルール

- `authorised` が `true` の場合のみ注文処理が続行される
- `authorised` が `false` の場合、`PaymentDeclinedException` (HTTP 406) がスローされる
- レスポンスが null の場合も、"Unable to parse authorisation packet" メッセージで `PaymentDeclinedException` がスローされる

#### 決済結果パターン

| amount の値 | authorised | message | 注文サービスの挙動 |
|------------|-----------|---------|------------------|
| 0 以下 | - | - | ErrInvalidPaymentAmount（HTTP 500） |
| 0 < amount <= 105 | true | "Payment authorised" | 注文処理続行 |
| amount > 105 | false | "Payment declined: amount exceeds 105.00" | PaymentDeclinedException (HTTP 406) |

### Shipment （値オブジェクト）

**説明**: 配送情報を表す値オブジェクト。配送の識別子と名前を保持する。注文サービスから Shipping サービスへ送信され、RabbitMQ キュー (`shipping-task`) に投入された後、同じ Shipment が返却されて CustomerOrder に埋め込まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 配送の一意識別子 | デフォルトで UUID が自動生成される |
| name | String | 配送名（顧客ID） | 注文サービスから顧客IDが設定される |

#### 関係性

```mermaid
erDiagram
    CustomerOrder ||--o| Shipment : "shipped by"
    PaymentRequest ||--|| Address : "includes"
    PaymentRequest ||--|| Card : "includes"
    PaymentRequest ||--|| Customer : "includes"
```

#### ビジネスルール

- Shipment の ID はデフォルトで UUID (v4) が自動生成される
- Shipment の等値性は `id` フィールドで判定される
- 注文サービスは `new Shipment(customerId)` で Shipment を構築し、Shipping サービスへ POST する
- Shipping サービスは受信した Shipment を Jackson2Json でシリアライズし RabbitMQ に投入する

### NewOrderResource （リソース）

**説明**: 注文作成 API (`POST /orders`) のリクエストボディを表すリソースクラス。各フィールドは外部サービスへのURIであり、実際のデータはこれらのURIから非同期に取得される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| customer | URI | 顧客情報のURI | `@URL` バリデーション |
| address | URI | 住所情報のURI | `@URL` バリデーション |
| card | URI | カード情報のURI | `@URL` バリデーション |
| items | URI | カート商品明細のURI | `@URL` バリデーション |

## サービス

### AsyncGetService

**説明**: 外部マイクロサービスへの非同期HTTP呼び出しを行うサービスクラス。Spring の `@Async` アノテーションを利用して非同期処理を実現する。

#### メソッド

| メソッド | 説明 |
|---------|------|
| `getResource(URI, ResourceType)` | HAL+JSON 形式で単一リソースを非同期取得（User サービスの Customer, Address, Card） |
| `getDataList(URI, ResourcesType)` | HAL+JSON 形式でリソースコレクションを非同期取得 |
| `getDataList(URI, ParameterizedTypeReference)` | JSON 形式でリストを非同期取得（Cart サービスの Items） |
| `postResource(URI, body, ParameterizedTypeReference)` | JSON 形式で POST リクエストを非同期送信（Payment, Shipping） |

## 外部サービス連携

### サービスURI構成

外部サービスのURIは `OrdersConfigurationProperties` で管理される:

| サービス | URI パターン | デフォルトホスト | 技術スタック |
|---------|-------------|----------------|-------------|
| Payment | `http://payment{domain}/paymentAuth` | payment | Go / go-kit |
| Shipping | `http://shipping{domain}/shipping` | shipping | Java / Spring Boot |

- `domain` プロパティにより、サービスディスカバリのドメイン名を設定可能（例: `.svc.cluster.local`）
- デフォルトではドメインは空文字（ローカル/Docker Compose 環境向け）

### エラーハンドリング

| 例外クラス | HTTP ステータス | 発生条件 |
|-----------|----------------|---------|
| InvalidOrderException | 406 NOT_ACCEPTABLE | 注文リクエストに必須項目が不足 |
| PaymentDeclinedException | 406 NOT_ACCEPTABLE | 決済が拒否された / レスポンスが null |
| IllegalStateException | 500 | タイムアウトまたは IO エラー |

## ドメインルール

### 決済フロー

1. 注文の合計金額を算出（商品合計 + 送料 4.99）
2. Address, Card, Customer, amount を含む PaymentRequest を構築
3. Payment サービスの `/paymentAuth` エンドポイントへ POST
4. PaymentResponse を受信
   - 決済サービスは amount のみで判定（address, card, customer は無視される）
   - サーキットブレーカー (Handy Breaker, 閾値 0.2) で保護されている
5. `authorised == true` であれば配送フローへ進む
6. `authorised == false` または null の場合、注文を拒否

### 配送フロー

1. Customer リソースの HATEOAS リンクから顧客IDを正規表現 `[\w-]+$` で抽出
2. 顧客IDを name として Shipment オブジェクトを構築（`new Shipment(customerId)`）
3. Shipping サービスの `/shipping` エンドポイントへ POST
4. Shipping サービスは受信した Shipment を RabbitMQ キュー (`shipping-task`) に投入
   - Jackson2Json でシリアライズ
   - TopicExchange `shipping-task-exchange` 経由でルーティング
   - **RabbitMQ 障害時も例外を握りつぶし正常応答を返す（Graceful Degradation）**
5. 返却された Shipment を CustomerOrder に設定

### タイムアウト制御

- 全ての外部サービス呼び出しに対して `Future.get(timeout, TimeUnit.SECONDS)` でタイムアウトが適用される
- デフォルトタイムアウトは 5 秒（`http.timeout` プロパティで変更可能）
- タイムアウト発生時は `IllegalStateException` がスローされる
- Shipping サービスの RabbitMQ 接続タイムアウトは 5000ms（別途設定）

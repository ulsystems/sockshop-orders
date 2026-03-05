---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T04:18:00Z"
  extractor: "devin"
project:
  name: "sockshop-orders"
  language: "java"
  framework: "spring-boot"
domains:
  - "payment-and-shipping"
---

# 決済・配送 (Payment & Shipping)

## 概要

決済・配送ドメインは、注文確定プロセスにおける外部サービスとの連携を担うサブドメインである。注文サービスは自身では決済処理や配送手配を行わず、それぞれ Payment サービスと Shipping サービスに委譲する。

処理フロー:
1. **決済認可**: 注文の合計金額・顧客情報・カード情報・住所を Payment サービスへ送信し、認可を得る
2. **配送手配**: 決済が承認された場合、顧客IDを Shipping サービスへ送信し、配送情報を取得する

## エンティティ

### PaymentRequest

**説明**: 決済サービスへの認可リクエストを表す値オブジェクト。注文に関連する住所、カード、顧客情報と注文合計金額を含む。`values` パッケージと `resources` パッケージに同一の定義が存在する（コントローラでは `values.PaymentRequest` を使用）。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| address | Address | 顧客の住所情報 | - |
| card | Card | 決済カード情報 | - |
| customer | Customer | 顧客情報 | - |
| amount | float | 決済金額（注文合計） | - |

#### ビジネスルール

- PaymentRequest は注文合計金額の算出後に構築される
- 決済サービスのエンドポイント (`/paymentAuth`) へ POST で送信される

### PaymentResponse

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

### Shipment

**説明**: 配送情報を表す値オブジェクト。配送の識別子と名前を保持する。配送サービスから取得され、CustomerOrder に埋め込まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 配送の一意識別子 | デフォルトで UUID が自動生成される |
| name | String | 配送名 | - |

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

### NewOrderResource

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
| `getResource(URI, ResourceType)` | HAL+JSON 形式で単一リソースを非同期取得 |
| `getDataList(URI, ResourcesType)` | HAL+JSON 形式でリソースコレクションを非同期取得 |
| `getDataList(URI, ParameterizedTypeReference)` | JSON 形式でリストを非同期取得 |
| `postResource(URI, body, ParameterizedTypeReference)` | JSON 形式で POST リクエストを非同期送信 |

## 外部サービス連携

### サービスURI構成

外部サービスのURIは `OrdersConfigurationProperties` で管理される:

| サービス | URI パターン | デフォルトホスト |
|---------|-------------|----------------|
| Payment | `http://payment{domain}/paymentAuth` | payment |
| Shipping | `http://shipping{domain}/shipping` | shipping |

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
5. `authorised == true` であれば配送フローへ進む
6. `authorised == false` または null の場合、注文を拒否

### 配送フロー

1. Customer リソースの HATEOAS リンクから顧客IDを抽出
2. 顧客IDを name として Shipment オブジェクトを構築
3. Shipping サービスの `/shipping` エンドポイントへ POST
4. 返却された Shipment を CustomerOrder に設定

### タイムアウト制御

- 全ての外部サービス呼び出しに対して `Future.get(timeout, TimeUnit.SECONDS)` でタイムアウトが適用される
- デフォルトタイムアウトは 5 秒（`http.timeout` プロパティで変更可能）
- タイムアウト発生時は `IllegalStateException` がスローされる

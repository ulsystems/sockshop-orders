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
---

# 注文 (Ordering)

## 概要

注文ドメインは sockshop-orders サービスのコアドメインである。顧客からの注文リクエストを受け付け、外部サービス（User, Cart, Payment, Shipping）と連携して注文を確定し、MongoDBに永続化する。

注文の作成フローは以下の通り:

1. クライアントが `POST /orders` に顧客・住所・カード・商品の各URIを送信
2. 各URIから非同期で情報を取得（AsyncGetService経由、タイムアウト: 5秒）
3. 商品明細から合計金額を算出（商品合計 + 送料 4.99）
4. 決済サービスへ認可リクエストを送信（金額が105以下であれば認可される）
5. 決済が承認された場合、配送サービスへ配送手配を依頼（RabbitMQキューに投入される）
6. 全情報を集約して CustomerOrder を生成し、MongoDB に保存
7. 保存された注文を HTTP 201 で返却

## エンティティ

### CustomerOrder （集約ルート / Aggregate Root）

**説明**: 顧客の注文を表すルートエンティティ（集約ルート）。MongoDB の `customerOrder` コレクションに `@Document` として永続化される。注文に関するすべての情報（顧客、住所、カード、商品明細、配送、合計金額）を集約して保持する。外部サービスから取得したデータは注文時点のスナップショットとして埋め込まれるため、後から元データが変更されても注文時の情報が保持される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 注文の一意識別子 | `@Id` MongoDB自動生成 |
| customerId | String | 顧客ID | HATEOASリンクから正規表現 `[\w-]+$` で抽出 |
| customer | Customer | 顧客情報 | 埋め込みオブジェクト（スナップショット） |
| address | Address | 配送先住所 | 埋め込みオブジェクト（スナップショット） |
| card | Card | 決済カード情報 | 埋め込みオブジェクト（スナップショット） |
| items | Collection\<Item\> | 注文商品明細のコレクション | 埋め込みコレクション |
| shipment | Shipment | 配送情報 | 埋め込みオブジェクト |
| date | Date | 注文日時 | 注文作成時のシステム日時で自動設定 |
| total | float | 合計金額 | 商品合計 + 送料(4.99) |

#### 関係性

```mermaid
erDiagram
    CustomerOrder ||--|| Customer : "belongs to"
    CustomerOrder ||--|| Address : "ships to"
    CustomerOrder ||--|| Card : "paid with"
    CustomerOrder ||--o{ Item : "contains"
    CustomerOrder ||--o| Shipment : "shipped by"
```

#### ビジネスルール

- 注文作成には customer, address, card, items の全てが必須。いずれかが null の場合 `InvalidOrderException` (HTTP 406) がスローされる
- 合計金額は `商品明細の (数量 × 単価) の合計 + 送料 (4.99)` で算出される
- 決済サービスで認可が拒否された場合 `PaymentDeclinedException` (HTTP 406) がスローされ、注文は作成されない
- 決済レスポンスが null の場合も `PaymentDeclinedException` がスローされる
- 外部サービスへの呼び出しはタイムアウト制御されており、デフォルト5秒。タイムアウト時は `IllegalStateException` がスローされる
- 注文日時 (`date`) は注文作成時のサーバー時刻が自動設定される
- 決済サービスは金額のみで認可判定を行う（デフォルト上限: 105）。PaymentRequest に含まれる address, card, customer は決済サービスでは使用されない

### Item （エンティティ / Entity）

**説明**: 注文に含まれる個別の商品明細を表すエンティティ。商品ID、数量、単価を保持する。Cartサービスでは Item は MongoDB に `@Document` として永続化され、Cart からは `@DBRef` で参照される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 明細の一意識別子 | `@Id` MongoDB自動生成 |
| itemId | String | 商品カタログ上のID | `@NotNull` 必須 |
| quantity | int | 数量 | デフォルト値: 1 |
| unitPrice | float | 単価 | デフォルト値: 0 |

#### ビジネスルール

- `itemId` は null であってはならない（`@NotNull` バリデーション）
- Item の等値性は `itemId` フィールドで判定される（`equals` メソッド）
- デフォルトコンストラクタでは数量 1、単価 0 で初期化される
- Cartサービスでは同一 `itemId` の商品を追加すると数量がインクリメントされる
- Cartサービスでの Item 更新は PATCH で行い、既存の値に新しい値をマージする

### Cart （外部サービスエンティティ）

**説明**: 顧客のショッピングカートを表すエンティティ。Cart サービスから取得される。注文作成時には Cart 内の Item リストが注文明細として使用される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カートの一意識別子 | `@Id` MongoDB自動生成 |
| customerId | String | 顧客ID | `@NotNull` 必須 |
| items | List\<Item\> | カート内の商品明細リスト | `@DBRef` Item への参照 |

#### ビジネスルール

- カートは顧客IDと紐づく（`@NotNull`）
- Item の追加・削除は `add()` / `remove()` メソッドで行う（メソッドチェーン対応）
- Cartサービスはセッションカートと顧客カートのマージ機能を提供する（`GET /carts/{customerId}/merge?sessionId={sessionId}`）
- カート削除時は `DELETE /carts/{customerId}` で実行される

## リポジトリ

### CustomerOrderRepository

**説明**: `MongoRepository<CustomerOrder, String>` を継承した Spring Data リポジトリ。`@RepositoryRestResource` により REST API として `/orders` エンドポイントが自動公開される。

#### 公開エンドポイント

| メソッド | パス | 説明 |
|---------|------|------|
| POST | `/orders` | 新規注文の作成（OrdersController で処理） |
| GET | `/orders` | 全注文の一覧取得（Spring Data REST 自動生成） |
| GET | `/orders/{id}` | 注文IDによる個別取得（Spring Data REST 自動生成） |
| GET | `/orders/search/customerId?custId={id}` | 顧客IDによる注文検索 |

## ドメインルール

### 注文作成フロー

1. **バリデーション**: リクエストボディの customer, address, card, items が全て非 null であること
2. **情報取得**: 各URIから非同期に Customer, Address, Card, Items を取得（タイムアウト: 5秒）
   - Customer, Address, Card は User サービス（Go/go-kit）から HAL+JSON 形式で取得
   - Items は Cart サービス（Java/Spring Boot）から JSON 配列で取得
3. **金額算出**: `calculateTotal()` で合計金額を計算（商品合計 + 送料 4.99）
4. **決済認可**: PaymentRequest を構築し、Payment サービスへ POST（`/paymentAuth`）
   - Payment サービス（Go/go-kit）は金額のみで判定（上限: デフォルト105）
   - サーキットブレーカー（Handy Breaker, 閾値 0.2）で保護されている
5. **決済結果確認**: PaymentResponse の `authorised` が true であること
6. **配送手配**: Shipping サービスへ customerId を POST し、Shipment を取得
   - Shipping サービス（Java/Spring Boot）は受信した Shipment を RabbitMQ キュー (`shipping-task`) に投入
   - RabbitMQ 接続失敗時もレスポンスは返却される（graceful degradation: "Accepting anyway"）
7. **注文生成**: 全データを集約して CustomerOrder を構築
8. **永続化**: CustomerOrderRepository を通じて MongoDB に保存
9. **応答**: 保存された CustomerOrder を HTTP 201 で返却

### 送料計算

- 現在のロジックでは送料は **固定 4.99** である
- 商品の合計金額に関わらず一律に加算される

### 外部サービス間のデータマッピング

注文サービスが外部サービスから取得するデータと、各外部サービスが実際に保持するデータの間にはギャップがある:

| データ | 注文サービスでの利用 | 外部サービスでの実態 |
|--------|--------------------|--------------------|
| Customer | firstName, lastName, username を埋め込み保存 | User サービスでは email, password, salt も保持（注文サービスには返却されない） |
| Address | 全フィールドを埋め込み保存 | User サービスの MongoDB `addresses` コレクションから取得 |
| Card | longNum, expires, ccv を埋め込み保存 | User サービスではログイン時にマスキング。注文サービスへは非マスク状態で提供される |
| Items | itemId, quantity, unitPrice のリスト | Cart サービスでは `@DBRef` で Item を参照。注文サービスではフラット化されたリストとして取得 |
| PaymentRequest | address, card, customer, amount を送信 | Payment サービスでは amount のみを使用して認可判定 |
| Shipment | id, name を保存 | Shipping サービスでは RabbitMQ に投入後、同じ Shipment を返却 |

## テストシナリオマトリクス

### 正常系

| # | シナリオ | 前提条件 | 期待結果 |
|---|---------|---------|---------|
| N-1 | 標準的な注文作成 | 有効な customer, address, card, items URI | HTTP 201、CustomerOrder が返却される |
| N-2 | 複数商品の注文 | カートに複数種類の商品 | 合計金額 = Σ(数量×単価) + 4.99 |
| N-3 | 上限金額ぎりぎりの注文 | 合計金額 = 105.00 | 決済認可成功、注文作成される |
| N-4 | 最小金額の注文 | 商品1個、最低単価 | 決済認可成功 |

### 異常系 - バリデーションエラー

| # | シナリオ | 前提条件 | 期待結果 |
|---|---------|---------|---------|
| E-1 | customer URI 未指定 | customer = null | HTTP 406 InvalidOrderException |
| E-2 | address URI 未指定 | address = null | HTTP 406 InvalidOrderException |
| E-3 | card URI 未指定 | card = null | HTTP 406 InvalidOrderException |
| E-4 | items URI 未指定 | items = null | HTTP 406 InvalidOrderException |

### 異常系 - 決済エラー

| # | シナリオ | 前提条件 | 期待結果 |
|---|---------|---------|---------|
| E-5 | 決済金額超過 | 合計金額 > 105 (デフォルト上限) | HTTP 406 PaymentDeclinedException "Payment declined: amount exceeds 105.00" |
| E-6 | 決済レスポンス null | Payment サービスが null を返却 | HTTP 406 PaymentDeclinedException "Unable to parse authorisation packet" |
| E-7 | 決済金額ゼロ | 全商品の unitPrice = 0（送料のみ） | 決済認可成功（4.99 <= 105） |
| E-8 | 決済サービスのサーキットブレーカーOPEN | Payment サービスの連続エラー率 >= 20% | サーキットブレーカーが開き、即座にエラー返却 |

### 異常系 - 外部サービス障害

| # | シナリオ | 前提条件 | 期待結果 |
|---|---------|---------|---------|
| E-9 | User サービスタイムアウト | Customer/Address/Card の取得が5秒超 | HTTP 500 IllegalStateException "timeout" |
| E-10 | Cart サービスタイムアウト | Items の取得が5秒超 | HTTP 500 IllegalStateException "timeout" |
| E-11 | Payment サービスタイムアウト | 決済認可が5秒超 | HTTP 500 IllegalStateException "timeout" |
| E-12 | Shipping サービスタイムアウト | 配送手配が5秒超 | HTTP 500 IllegalStateException "timeout" |
| E-13 | User サービスIOエラー | 接続拒否・DNS解決失敗 | HTTP 500 IllegalStateException "IO error" |
| E-14 | Shipping サービス RabbitMQ障害 | RabbitMQ 接続失敗 | Shipping サービスが例外を握りつぶし正常応答（"Accepting anyway"パターン） |

### エッジケース

| # | シナリオ | 前提条件 | 期待結果 |
|---|---------|---------|---------|
| EC-1 | 金額境界値（上限超過ぎりぎり） | 合計金額 = 105.01 | 決済拒否 |
| EC-2 | カートが空 | items URI は有効だが空リスト | 合計金額 = 4.99（送料のみ）、決済認可される |
| EC-3 | 顧客IDパース失敗 | HATEOAS リンクが不正な形式 | IllegalStateException "Could not parse user ID" |
| EC-4 | 同時注文 | 同一顧客が同時に複数注文 | 各注文が独立に処理される（排他制御なし） |
| EC-5 | HAL+JSON パースエラー | User サービスが不正なJSON返却 | HTTP 500 IllegalStateException |

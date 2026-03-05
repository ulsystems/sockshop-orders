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
  - "ordering"
---

# 注文 (Ordering)

## 概要

注文ドメインは sockshop-orders サービスのコアドメインである。顧客からの注文リクエストを受け付け、外部サービス（User, Cart, Payment, Shipping）と連携して注文を確定し、MongoDBに永続化する。

注文の作成フローは以下の通り:

1. クライアントが `POST /orders` に顧客・住所・カード・商品の各URIを送信
2. 各URIから非同期で情報を取得（AsyncGetService経由）
3. 商品明細から合計金額を算出（商品合計 + 送料 4.99）
4. 決済サービスへ認可リクエストを送信
5. 決済が承認された場合、配送サービスへ配送手配を依頼
6. 全情報を集約して CustomerOrder を生成し、MongoDB に保存
7. 保存された注文を HTTP 201 で返却

## エンティティ

### CustomerOrder

**説明**: 顧客の注文を表すルートエンティティ（集約ルート）。MongoDB の `customerOrder` コレクションに `@Document` として永続化される。注文に関するすべての情報（顧客、住所、カード、商品明細、配送、合計金額）を集約して保持する。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 注文の一意識別子 | `@Id` MongoDB自動生成 |
| customerId | String | 顧客ID | 外部Userサービスから取得したURLより解析 |
| customer | Customer | 顧客情報 | 埋め込みオブジェクト |
| address | Address | 配送先住所 | 埋め込みオブジェクト |
| card | Card | 決済カード情報 | 埋め込みオブジェクト |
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

### Item

**説明**: 注文に含まれる個別の商品明細を表すエンティティ。商品ID、数量、単価を保持する。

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

### Cart

**説明**: 顧客のショッピングカートを表すエンティティ。Cart サービスから取得される。注文作成時には Cart 内の Item リストが注文明細として使用される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カートの一意識別子 | `@Id` MongoDB自動生成 |
| customerId | String | 顧客ID | `@NotNull` 必須 |
| items | List\<Item\> | カート内の商品明細リスト | `@DBRef` Item への参照 |

#### ビジネスルール

- カートは顧客IDと紐づく（`@NotNull`）
- Item の追加・削除は `add()` / `remove()` メソッドで行う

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
2. **情報取得**: 各URIから非同期に Customer, Address, Card, Items を取得（タイムアウト付き）
3. **金額算出**: `calculateTotal()` で合計金額を計算（商品合計 + 送料 4.99）
4. **決済認可**: PaymentRequest を構築し、Payment サービスへ POST
5. **決済結果確認**: PaymentResponse の `authorised` が true であること
6. **配送手配**: Shipping サービスへ customerId を POST し、Shipment を取得
7. **注文生成**: 全データを集約して CustomerOrder を構築
8. **永続化**: CustomerOrderRepository を通じて MongoDB に保存
9. **応答**: 保存された CustomerOrder を HTTP 201 で返却

### 送料計算

- 現在のロジックでは送料は **固定 4.99** である
- 商品の合計金額に関わらず一律に加算される

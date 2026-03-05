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
  - "customer"
---

# 顧客 (Customer)

## 概要

顧客ドメインは、注文に関連する顧客情報を表現するサブドメインである。本サービスでは顧客情報は外部の User サービスで管理されており、注文作成時にURIを通じて取得される。取得された顧客情報は CustomerOrder エンティティ内に埋め込みオブジェクトとして保存される。

顧客ドメインには以下のエンティティが含まれる:
- **Customer**: 顧客の基本情報（名前、ユーザー名）と関連する住所・カード情報
- **Address**: 顧客の配送先住所
- **Card**: 顧客の決済用クレジットカード情報

## エンティティ

### Customer

**説明**: 注文を行う顧客を表すエンティティ。外部 User サービスから取得され、注文内に埋め込まれる。`@Document` アノテーション付きで MongoDB ドキュメントとしても定義されているが、本サービスでは主に CustomerOrder 内の埋め込みオブジェクトとして使用される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 顧客の一意識別子 | `@Id` |
| firstName | String | 名前（ファーストネーム） | - |
| lastName | String | 姓（ラストネーム） | - |
| username | String | ユーザー名 | 等値性判定に使用 |
| addresses | List\<Address\> | 住所のリスト | `@DBRef(lazy = true)` 遅延読み込み |
| cards | List\<Card\> | カードのリスト | `@DBRef(lazy = true)` 遅延読み込み |

#### 関係性

```mermaid
erDiagram
    Customer ||--o{ Address : "has many"
    Customer ||--o{ Card : "has many"
    Customer ||--o{ CustomerOrder : "places"
```

#### ビジネスルール

- Customer の等値性は `id` と `username` の組み合わせで判定される
- `hashCode` は `id` と `username` から算出される
- `addresses` と `cards` は `@DBRef(lazy = true)` で遅延読み込みされる

### Address

**説明**: 顧客の住所を表すエンティティ。番地、通り、市区町村、郵便番号、国で構成される。注文時の配送先として CustomerOrder に埋め込まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 住所の一意識別子 | `@Id` |
| number | String | 番地（建物番号） | - |
| street | String | 通り名 | - |
| city | String | 市区町村 | - |
| postcode | String | 郵便番号 | - |
| country | String | 国名 | - |

#### ビジネスルール

- Address の等値性は `id` フィールドのみで判定される

### Card

**説明**: 顧客の決済用クレジットカード情報を表すエンティティ。カード番号、有効期限、セキュリティコードを保持する。注文時の決済手段として CustomerOrder に埋め込まれ、決済リクエスト (PaymentRequest) にも含まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カードの一意識別子 | `@Id` |
| longNum | String | クレジットカード番号 | - |
| expires | String | 有効期限 | - |
| ccv | String | セキュリティコード (CCV) | - |

#### ビジネスルール

- Card の等値性は `id` フィールドのみで判定される

## ドメインルール

### 外部サービスとの連携

- Customer, Address, Card の情報は全て外部 User サービスから取得される
- 注文作成リクエスト (`NewOrderResource`) では、各情報の URI を指定する:
  - `customer`: 顧客情報の URI（例: `http://user-service/customers/1`）
  - `address`: 住所情報の URI（例: `http://user-service/addresses/1`）
  - `card`: カード情報の URI（例: `http://user-service/cards/1`）
- 取得は `AsyncGetService` を通じて非同期に行われ、HAL+JSON 形式でデシリアライズされる
- 顧客IDは、取得した Customer リソースの HATEOAS リンク (`getId().getHref()`) からパターンマッチで抽出される

### データの二重管理

- Customer エンティティには `@Document` アノテーションが付与されており、MongoDB ドキュメントとしても定義されている
- ただし本サービスでは Customer の CRUD は行わず、外部サービスから取得したデータを CustomerOrder 内に埋め込む形で保存する
- これは注文時点でのスナップショットとして機能し、後から顧客情報が変更されても注文時の情報が保持される

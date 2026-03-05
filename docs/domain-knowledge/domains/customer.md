---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T04:35:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-user"
project:
  name: "sockshop-orders"
  language: "mixed (java, go)"
  framework: "spring-boot, go-kit"
domains:
  - "customer"
---

# 顧客 (Customer)

## 概要

顧客ドメインは、注文に関連する顧客情報を表現するサブドメインである。本サービスでは顧客情報は外部の User サービス（Go / go-kit）で管理されており、注文作成時にURIを通じて HAL+JSON 形式で取得される。取得された顧客情報は CustomerOrder エンティティ内に埋め込みオブジェクト（スナップショット）として保存される。

顧客ドメインには以下のエンティティが含まれる:
- **Customer**: 顧客の基本情報（名前、ユーザー名）と関連する住所・カード情報
- **Address**: 顧客の配送先住所
- **Card**: 顧客の決済用クレジットカード情報

## User サービスの詳細（外部サービス）

User サービスは Go 言語で実装されたマイクロサービスで、go-kit フレームワーク、OpenTracing（Zipkin）、Prometheus メトリクスを使用している。

### 技術スタック

| 項目 | 詳細 |
|------|------|
| 言語 | Go |
| フレームワーク | go-kit |
| データベース | MongoDB (mgo v2 ドライバ) |
| DB名 | `users` |
| コレクション | `customers`, `addresses`, `cards` |
| レスポンス形式 | HAL+JSON (`application/hal+json`) |
| 分散トレーシング | OpenTracing (Zipkin) |
| メトリクス | Prometheus |
| 接続タイムアウト | 5秒（MongoDB接続） |

### API エンドポイント一覧

| メソッド | パス | 説明 | 認証 |
|---------|------|------|------|
| GET | `/login` | ユーザーログイン | Basic Auth (username:password) |
| POST | `/register` | ユーザー登録 | なし |
| GET | `/customers` | 全顧客一覧取得 | なし |
| GET | `/customers/{id}` | 顧客個別取得 | なし |
| POST | `/customers` | 顧客登録 | なし |
| GET | `/addresses` | 全住所一覧取得 | なし |
| GET | `/addresses/{id}` | 住所個別取得 | なし |
| POST | `/addresses` | 住所登録 | なし |
| GET | `/cards` | 全カード一覧取得 | なし |
| GET | `/cards/{id}` | カード個別取得 | なし |
| POST | `/cards` | カード登録 | なし |
| DELETE | `/{entity}/{id}` | 顧客/住所/カードの削除 | なし |
| GET | `/health` | ヘルスチェック | なし |

### 認証・セキュリティ

- **ログイン**: Basic Auth (Authorization ヘッダ) でユーザー名・パスワードを送信
- **パスワードハッシュ**: SHA1(salt + password) で保存
  - ソルトは顧客ごとに `crypto/rand` で16バイト生成
  - パスワード検証: `calculated == stored` で比較
- **カード番号マスキング**: ログイン時に `MaskCC()` メソッドでカード番号の末尾4桁以外を `*` に置換
- **JSONシリアライズ除外**: `password`, `salt`, `email` フィールドは `json:"-"` タグにより API レスポンスに含まれない

### データベーススキーマ

#### customers コレクション

| フィールド | BSON名 | 型 | 制約 |
|-----------|--------|-----|------|
| _id | _id | ObjectId | 自動生成 |
| firstName | firstName | String | - |
| lastName | lastName | String | - |
| username | username | String | **一意インデックス** |
| password | password | String | SHA1ハッシュ化 (省略可) |
| email | email | String | - |
| salt | salt | String | パスワードハッシュ用 |

#### addresses コレクション

| フィールド | BSON名 | 型 | 制約 |
|-----------|--------|-----|------|
| _id | _id | ObjectId | 自動生成 |
| street | street | String | 省略可 |
| number | number | String | 省略可 |
| country | country | String | 省略可 |
| city | city | String | 省略可 |
| postcode | postcode | String | 省略可 |

#### cards コレクション

| フィールド | BSON名 | 型 | 制約 |
|-----------|--------|-----|------|
| _id | _id | ObjectId | 自動生成 |
| longNum | longNum | String | - |
| expires | expires | String | - |
| ccv | ccv | String | - |

### バリデーションルール（User サービス側）

- **ユーザー登録**: `firstName`, `lastName`, `username`, `password` が全て必須
- **username**: MongoDB の一意インデックスにより重複不可
- **カスケード削除**: 顧客を削除すると、関連する全ての住所・カードも削除される

## エンティティ（注文サービス側の定義）

### Customer （値オブジェクト※）

**説明**: 注文を行う顧客を表すエンティティ。外部 User サービスから HAL+JSON 形式で取得され、注文内にスナップショットとして埋め込まれる。`@Document` アノテーション付きで MongoDB ドキュメントとしても定義されているが、本サービスでは主に CustomerOrder 内の埋め込みオブジェクトとして使用される。

※ User サービスではエンティティだが、注文サービス内では注文時点のスナップショットとして値オブジェクト的に扱われる

#### 属性

| 属性名 | 型 | 説明 | 制約 | User サービス側の対応 |
|--------|-----|------|------|---------------------|
| id | String | 顧客の一意識別子 | `@Id` | MongoDB ObjectId |
| firstName | String | 名前（ファーストネーム） | - | 登録時必須 |
| lastName | String | 姓（ラストネーム） | - | 登録時必須 |
| username | String | ユーザー名 | 等値性判定に使用 | 一意インデックス、登録時必須 |
| addresses | List\<Address\> | 住所のリスト | `@DBRef(lazy = true)` 遅延読み込み | 別コレクション (addresses) |
| cards | List\<Card\> | カードのリスト | `@DBRef(lazy = true)` 遅延読み込み | 別コレクション (cards) |
| - | - | パスワード (注文サービスには存在しない) | - | SHA1+Salt でハッシュ化保存 |
| - | - | メールアドレス (注文サービスには存在しない) | - | JSON出力時は除外 |
| - | - | ソルト (注文サービスには存在しない) | - | パスワードハッシュ用 |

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

### Address （値オブジェクト）

**説明**: 顧客の住所を表すエンティティ。番地、通り、市区町村、郵便番号、国で構成される。注文時の配送先として CustomerOrder に埋め込まれる。User サービスでは MongoDB の `addresses` コレクションに独立して永続化されている。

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
- User サービスでは全フィールドが省略可能（`bson:"...,omitempty"`）

### Card （値オブジェクト）

**説明**: 顧客の決済用クレジットカード情報を表すエンティティ。カード番号、有効期限、セキュリティコードを保持する。注文時の決済手段として CustomerOrder に埋め込まれ、決済リクエスト (PaymentRequest) にも含まれる。User サービスでは MongoDB の `cards` コレクションに永続化されている。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カードの一意識別子 | `@Id` |
| longNum | String | クレジットカード番号 | User サービスのログイン時にマスキング |
| expires | String | 有効期限 | - |
| ccv | String | セキュリティコード (CCV) | - |

#### ビジネスルール

- Card の等値性は `id` フィールドのみで判定される
- User サービスでログイン時にカード番号がマスキングされるが、**注文サービスへは `/cards/{id}` 経由で非マスク状態で提供される**
- 決済サービスは PaymentRequest に含まれるカード情報を**使用しない**（金額のみで認可判定）

## ドメインルール

### 外部サービスとの連携

- Customer, Address, Card の情報は全て外部 User サービスから取得される
- 注文作成リクエスト (`NewOrderResource`) では、各情報の URI を指定する:
  - `customer`: 顧客情報の URI（例: `http://user/customers/{id}`）
  - `address`: 住所情報の URI（例: `http://user/addresses/{id}`）
  - `card`: カード情報の URI（例: `http://user/cards/{id}`）
- 取得は `AsyncGetService` を通じて非同期に行われ、HAL+JSON 形式でデシリアライズされる
- 顧客IDは、取得した Customer リソースの HATEOAS リンク (`getId().getHref()`) から正規表現 `[\w-]+$` で抽出される

### データの二重管理

- Customer エンティティには `@Document` アノテーションが付与されており、MongoDB ドキュメントとしても定義されている
- ただし本サービスでは Customer の CRUD は行わず、外部サービスから取得したデータを CustomerOrder 内に埋め込む形で保存する
- これは注文時点でのスナップショットとして機能し、後から顧客情報が変更されても注文時の情報が保持される

### サービス間のデータ構造差異

| フィールド | 注文サービス (Java) | User サービス (Go) | 差異 |
|-----------|--------------------|--------------------|------|
| Customer.id | String (`@Id`) | ObjectId (MongoDB `_id`) | 型は異なるが文字列として互換 |
| Customer.password | **存在しない** | String (SHA1ハッシュ) | 注文サービスには不要 |
| Customer.email | **存在しない** | String (`json:"-"`) | API レスポンスに含まれない |
| Customer.salt | **存在しない** | String | パスワードハッシュ用 |
| Address フィールド | 全フィールド一致 | 全フィールド一致（BSON `omitempty`） | 実質同一 |
| Card フィールド | 全フィールド一致 | 全フィールド一致 | 実質同一 |
| HAL リンク | HATEOAS Resource でラップ | `_links` フィールドで提供 | デシリアライズ方式が異なる |

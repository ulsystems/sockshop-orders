---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T05:15:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-user"
project:
  name: "sockshop-orders"
  language: "java"
  framework: "spring-boot"
domains:
  - "customer"
---

# 顧客 (Customer)

## 概要

顧客ドメインは、注文に関連する顧客情報・住所・カード情報を管理する。データの管理元は **sockshop-user** サービス（Go / go-kit）であり、sockshop-orders サービスは注文作成時にHTTP経由でこれらの情報を取得し、注文ドキュメントに埋め込んで保存する。

ordersサービス内での顧客ドメインの役割:
- userサービスから取得した顧客情報のスナップショットを注文に埋め込む
- 決済リクエスト（PaymentRequest）に顧客情報・住所・カード情報を含める

## ユースケース一覧

| ユースケース | アクター | 概要 | 対応API/画面 |
|-------------|---------|------|-------------|
| 顧客情報を取得する | ordersサービス（内部） | 注文作成時にuserサービスから顧客情報を非同期取得する | GET http://user/customers/{id} (HAL+JSON) |
| 住所情報を取得する | ordersサービス（内部） | 注文作成時にuserサービスから住所情報を非同期取得する | GET http://user/addresses/{id} (HAL+JSON) |
| カード情報を取得する | ordersサービス（内部） | 注文作成時にuserサービスから支払いカード情報を非同期取得する | GET http://user/cards/{id} (HAL+JSON) |

## エンティティ

### Customer

**説明**: 注文を行った顧客を表現するエンティティ。userサービスが管理するUserエンティティのサブセットとして定義されている。ordersサービスでは`@Document`アノテーションが付与されているが、独立したコレクションへの永続化は行われず、CustomerOrder内に埋め込まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 顧客の一意識別子 | `@Id` |
| firstName | String | 名 | userサービス側: 必須 |
| lastName | String | 姓 | userサービス側: 必須 |
| username | String | ユーザー名（ログインID） | userサービス側: 必須 |
| addresses | List\<Address\> | 住所一覧 | `@DBRef(lazy=true)` |
| cards | List\<Card\> | カード一覧 | `@DBRef(lazy=true)` |

> **注意**: ordersサービスのCustomerエンティティには `email`, `password`, `salt` フィールドが含まれていない。これはuserサービスのUserエンティティとの差分であり、注文処理に不要な機密情報を除外する設計と推測される。

#### ビジネスルール

- **同一性判定**: `id` と `username` で等価判定を行う（`equals()` メソッド）
- **@DBRefの遅延ロード**: addresses と cards は `@DBRef(lazy=true)` で定義されているが、実際にはuserサービスからHTTPで取得されるため、MongoDB内のDBRefとしてはほぼ使用されない
- **userサービスとの整合性**: userサービス側では顧客登録時に `firstName`, `lastName`, `Username`, `Password` が必須バリデーション対象

### Address

**説明**: 配送先住所を表現する値オブジェクト。userサービスで管理され、注文時にHTTPで取得される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 住所の一意識別子 | `@Id` |
| number | String | 番地 | - |
| street | String | 通り名 | - |
| city | String | 市区町村 | - |
| postcode | String | 郵便番号 | - |
| country | String | 国名 | - |

#### ビジネスルール

- **同一性判定**: `id` のみで等価判定を行う
- ordersサービス内にはバリデーションルールなし（userサービス側でも明示的なバリデーションは未定義）

### Card

**説明**: 支払いに使用するクレジットカード情報を表現する値オブジェクト。userサービスで管理され、注文時にHTTPで取得される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カードの一意識別子 | `@Id` |
| longNum | String | カード番号 | userサービス側: MaskCC()でマスキング可能 |
| expires | String | 有効期限 | - |
| ccv | String | セキュリティコード | - |

#### ビジネスルール

- **同一性判定**: `id` のみで等価判定を行う
- **カード番号マスキング**: userサービスにはMaskCC()メソッドが存在し、最後の4桁以外をアスタリスクに置換する。ただし、ordersサービスがuserサービスから取得するカード情報にマスキングが適用されるかは呼び出し元のAPIエンドポイントに依存する
- **セキュリティ上の懸念**: カード番号（longNum）とセキュリティコード（ccv）がそのまま注文ドキュメントに保存される可能性がある

#### 関係性

```mermaid
erDiagram
    Customer ||--|{ Address : "has many"
    Customer ||--|{ Card : "has many"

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
```

## userサービスとの対応関係

ordersサービスのエンティティとuserサービスのモデルの対応:

| ordersサービス | userサービス | 差分 |
|--------------|------------|------|
| Customer | users.User | ordersにはemail, password, salt, Linksフィールドがない |
| Address | users.Address | ordersにはLinksフィールドがない |
| Card | users.Card | ordersにはLinksフィールドがない |

### userサービスの主要APIエンドポイント（参考）

| メソッド | パス | 説明 |
|---------|------|------|
| GET | /customers/{id} | 顧客情報を取得（HAL+JSON, _linksを含む） |
| GET | /addresses/{id} | 住所情報を取得（HAL+JSON, _linksを含む） |
| GET | /cards/{id} | カード情報を取得（HAL+JSON, _linksを含む） |
| GET | /login | Basic認証でログイン |
| POST | /register | 新規ユーザー登録 |
| POST | /customers | 新規顧客作成 |
| POST | /addresses | 新規住所作成 |
| POST | /cards | 新規カード作成 |
| DELETE | /{entity}/{id} | エンティティの削除 |

## ドメインルール

### 顧客データの取得パターン
- ordersサービスはuserサービスからHAL+JSON形式でリソースを取得する
- `AsyncGetService.getResource()` がSpring HATEOASの `Resource<T>` 型でデシリアライズする
- 顧客ID（customerId）は、取得したCustomerリソースの `_links.self.href` URIから正規表現 `[\w-]+$` で抽出される

### データの一貫性
- 注文に埋め込まれた顧客情報はスナップショットであり、userサービスで後から変更されても注文ドキュメントは更新されない
- これにより注文時点の正確な顧客・住所・カード情報が保持される

---
source:
  repository: "https://github.com/ulsystems/sockshop-orders"
  branch: "master"
  commit: "546a10c"
  extracted_at: "2026-03-05T05:15:00Z"
  extractor: "devin"
  external_sources:
    - "https://github.com/ulsystems/sockshop-carts"
    - "https://github.com/ulsystems/sockshop-shipping"
project:
  name: "sockshop-orders"
  language: "java"
  framework: "spring-boot"
domains:
  - "fulfillment"
---

# フルフィルメント (Fulfillment)

## 概要

フルフィルメントドメインは、注文に含まれる商品明細（カート情報）と配送情報を管理する。商品明細は **sockshop-carts** サービス（Java / Spring Boot）から取得し、配送は **sockshop-shipping** サービス（Java / Spring Boot + RabbitMQ）に依頼する。

ordersサービス内でのフルフィルメントドメインの役割:
- cartsサービスからカート内商品一覧を取得し、注文に埋め込む
- 合計金額の計算元データ（quantity × unitPrice）を提供する
- shippingサービスに配送依頼を送信し、配送情報（Shipment）を注文に埋め込む

## ユースケース一覧

| ユースケース | アクター | 概要 | 対応API/画面 |
|-------------|---------|------|-------------|
| カート商品一覧を取得する | ordersサービス（内部） | 注文作成時にcartsサービスからカート内商品を非同期取得する | GET http://carts/{customerId}/items (JSON) |
| 配送を依頼する | ordersサービス（内部） | 決済承認後にshippingサービスに配送依頼を送信する | POST http://shipping/shipping (JSON) |

## エンティティ

### Item

**説明**: カート内の個別商品明細を表現する値オブジェクト。cartsサービスが管理するItemエンティティと同じ構造を持つ。注文作成時にcartsサービスから取得され、CustomerOrderのitemsコレクションに埋め込まれる。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 内部識別子 | `@Id` |
| itemId | String | 商品カタログ上のID | cartsサービス側: `@NotNull` |
| quantity | int | 数量 | cartsサービス側: デフォルト1 |
| unitPrice | float | 単価 | cartsサービス側: デフォルト0.0 |

#### ビジネスルール

- **同一性判定**: `itemId` で等価判定を行う（`equals()` メソッド）。idではなくitemIdで比較するため、同一商品の重複判定が可能
- **合計金額への貢献**: `quantity × unitPrice` が各商品の小計として合計金額の計算に使用される
- ordersサービス内では商品情報の変更・削除は行わない（読み取り専用）

### Cart

**説明**: 顧客の買い物かごを表現するエンティティ。ordersサービス内にエンティティ定義が存在するが、**OrdersControllerでは直接使用されていない**。カート情報はItem一覧として直接取得される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | カートの内部識別子 | `@Id` |
| customerId | String | 顧客ID | `@NotNull` |
| items | List\<Item\> | カート内商品一覧 | `@DBRef` |

#### ビジネスルール

- ordersサービスではCartエンティティは直接使用されない（Gap: 未使用コード）
- cartsサービスでは `GET /carts/{customerId}/items` で直接Item一覧が返される

### Shipment

**説明**: 配送情報を表現する値オブジェクト。shippingサービスに配送依頼を送信すると、UUID形式のIDが割り当てられたShipmentオブジェクトが返される。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| id | String | 配送の一意識別子 | UUID形式（shippingサービスが生成） |
| name | String | 配送名 | ordersサービスからは空文字列で送信 |

#### ビジネスルール

- **ID生成**: shippingサービス側で `UUID.randomUUID().toString()` により生成される
- **非同期キューイング**: shippingサービスはRabbitMQの `shipping-task` キューにShipmentを登録する。キューが停止していても配送依頼自体は受け付けられる（shippingサービスのフォールトトレラント設計）
- **配送名**: ordersサービスからは `name: ""` で送信される。shippingサービスでも名前の設定ロジックは見当たらない

### HealthCheck

**説明**: サービスの稼働状態を表現するリソース（DTO）。ドメインモデルではなく運用監視用の情報。

#### 属性

| 属性名 | 型 | 説明 | 制約 |
|--------|-----|------|------|
| service | String | サービス名 | "orders" / "orders-db" |
| status | String | 稼働状態 | "OK" / "err" |
| date | String | チェック日時 | ISO形式の文字列 |

#### 関係性

```mermaid
erDiagram
    Cart ||--|{ Item : "contains"
    CustomerOrder ||--|{ Item : "contains (snapshot)"
    CustomerOrder ||--o| Shipment : "shipped by"

    Cart {
        String id PK
        String customerId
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

## cartsサービスとの対応関係

| ordersサービス | cartsサービス | 差分 |
|--------------|-------------|------|
| Item (entities) | Item (entities) | 同一構造。cartsサービス側には `@NotNull(message=...)` メッセージ付きバリデーションあり |
| Cart (entities) | Cart (entities) | 同一構造だがordersサービスでは未使用 |

### cartsサービスの主要APIエンドポイント（参考）

| メソッド | パス | 説明 |
|---------|------|------|
| GET | /carts/{customerId} | カート全体を取得 |
| DELETE | /carts/{customerId} | カートを削除 |
| GET | /carts/{customerId}/merge?sessionId={id} | セッションカートと顧客カートをマージ |
| GET | /carts/{customerId}/items | カート内商品一覧を取得 |
| GET | /carts/{customerId}/items/{itemId} | 特定商品を取得 |
| POST | /carts/{customerId}/items | カートに商品を追加（既存の場合はquantity+1） |
| DELETE | /carts/{customerId}/items/{itemId} | カートから商品を削除 |
| PATCH | /carts/{customerId}/items | カート内商品を更新 |

### shippingサービスの主要APIエンドポイント（参考）

| メソッド | パス | 説明 |
|---------|------|------|
| GET | /shipping | 全配送情報を取得（文字列レスポンス） |
| GET | /shipping/{id} | 指定IDの配送情報を取得（文字列レスポンス） |
| POST | /shipping | 配送依頼を作成。RabbitMQキューに登録する |
| GET | /health | ヘルスチェック（RabbitMQ接続含む） |

## ドメインルール

### カート商品の取得パターン
- ordersサービスは `AsyncGetService.getDataList()` でカート商品一覧を取得する
- HAL+JSON形式のレスポンスから `_embedded` 内のデータリストをデシリアライズする
- 取得はFuture（非同期）で実行され、タイムアウト（デフォルト5秒）が適用される

### 配送依頼のパターン
- 決済承認後に `AsyncGetService.postResource()` でshippingサービスに配送依頼を送信する
- リクエストボディは `Shipment{id: customerId, name: ""}` （customerIdを配送IDとして使用）
- shippingサービスはリクエストを受け付けると、新しいUUIDのidを持つShipmentを返す
- 配送の実処理はRabbitMQキュー経由で非同期に行われる

### データの一貫性
- 注文に埋め込まれた商品明細はスナップショットであり、カートの後続変更は反映されない
- 配送情報も注文作成時のスナップショットとして保存される
- 注文作成後にカートはクリアされない（ordersサービスの責務外、フロントエンドまたは他のサービスが担当）

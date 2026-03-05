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
  - "customer"
  - "fulfillment"
---

# 用語集

> 最終更新: 2026-03-05T05:15:00Z

## コアドメイン

### 注文 (Ordering)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客注文 | CustomerOrder | 注文の集約ルート。顧客情報、住所、カード、商品明細、配送情報、合計金額、注文日時を含む一つの注文を表現する |
| 注文ID | Order ID (id) | MongoDBが自動生成する注文の一意識別子（String型） |
| 顧客ID | Customer ID (customerId) | 注文を行った顧客の識別子。userサービスのリソースURIから抽出される |
| 合計金額 | Total (total) | 注文の合計金額（float型）。商品合計 + 送料(4.99)で計算される |
| 注文日時 | Order Date (date) | 注文が作成された日時。デフォルトで現在時刻が設定される |
| 新規注文リクエスト | NewOrderResource | 注文作成時のリクエストDTO。customer, address, card, itemsの各URIを含む |
| 支払い拒否 | PaymentDeclinedException | 支払いが承認されなかった場合にスローされる例外。HTTPステータス406を返す |
| 不正注文 | InvalidOrderException | 必須フィールド（customer, address, card, items）が欠けている場合の例外。HTTPステータス406を返す |
| 送料 | Shipping Cost | 固定値 4.99。OrdersController内のcalculateTotal()でハードコードされている |
| HTTPタイムアウト | HTTP Timeout | 外部サービス呼び出しのタイムアウト値。デフォルト5秒（`http.timeout`プロパティで設定可能） |

### 顧客 (Customer)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客 | Customer | 注文を行うユーザー。firstName, lastName, usernameを持つ。userサービスが管理元 |
| 住所 | Address | 配送先住所。number(番地), street(通り), city(市区町村), postcode(郵便番号), country(国)で構成される |
| カード | Card | 支払いに使用するクレジットカード。longNum(カード番号), expires(有効期限), ccv(セキュリティコード)を持つ |
| ユーザー名 | Username | 顧客のログインID。Customerエンティティのequals判定に使用される |
| カード番号 | Long Number (longNum) | クレジットカードの番号（文字列型）。userサービスではマスキング処理（MaskCC）が行われるが、ordersサービスではそのまま保存される |

### フルフィルメント (Fulfillment)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| カート | Cart | 顧客の買い物かご。customerId と Item のコレクションを持つ。cartsサービスが管理元 |
| 商品明細 | Item | カート内の個別商品。itemId(商品識別子), quantity(数量), unitPrice(単価)を持つ |
| 商品ID | Item ID (itemId) | カタログ上の商品を識別するID。`@NotNull` 制約あり |
| 数量 | Quantity | 商品の注文数量（int型）。デフォルト1 |
| 単価 | Unit Price (unitPrice) | 商品の1個あたりの価格（float型） |
| 配送 | Shipment | 配送情報。id(UUID)とname(配送名)を持つ。shippingサービスがRabbitMQキューに登録する |
| 配送タスクキュー | shipping-task | RabbitMQのキュー名。shippingサービスがShipmentオブジェクトを非同期処理するために使用 |

### 決済 (Payment)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 支払い承認リクエスト | PaymentRequest | 決済サービスへ送信するリクエスト。address, card, customer, amountを含む |
| 支払い承認レスポンス | PaymentResponse | 決済サービスからの応答。authorised(承認フラグ), message(メッセージ)を含む |
| 承認フラグ | Authorised | 支払いが承認されたかどうかを示すブール値 |
| 拒否上限金額 | Decline Over Amount | paymentサービスで設定される上限金額。この金額を超える注文は支払い拒否となる |
| 支払い承認 | Payment Authorisation | paymentサービスの `/paymentAuth` エンドポイントで実行される支払い承認処理 |

### インフラ・運用

| 用語 | 英語名 | 説明 |
|------|--------|------|
| ヘルスチェック | HealthCheck | サービスとDBの稼働状態を返すDTO。service(サービス名), status("OK"/"err"), date(日時)を持つ |
| 非同期取得サービス | AsyncGetService | `@Async`アノテーションにより外部サービスへのHTTPリクエストを非同期で実行するサービスクラス |
| RESTプロキシテンプレート | RestProxyTemplate | HTTPプロキシ設定に対応したRestTemplateのラッパー。proxy.host, proxy.portで設定可能 |
| リポジトリRESTリソース | RepositoryRestResource | Spring Data RESTにより自動公開されるCRUDエンドポイント。`/orders`パスで公開 |
| HAL+JSON | HAL+JSON | Hypertext Application Language。Spring Data RESTがデフォルトで使用するハイパーメディア形式 |
| MongoDB接続タイムアウト | Server Selection Timeout | MongoDBサーバー選択のタイムアウト。10,000ミリ秒（10秒）に設定 |
| 分散トレーシング | Distributed Tracing | Zipkinを使用した分散トレーシング。`spring.zipkin.enabled`で有効/無効を切り替え |

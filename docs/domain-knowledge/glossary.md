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
  - "customer"
  - "payment-and-shipping"
---

# 用語集

> 最終更新: 2026-03-05T04:35:00Z
> 外部サービス調査に基づくブラッシュアップ版

## コアドメイン

### 注文 (Ordering)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客注文 | CustomerOrder | 顧客が行った注文を表すルートエンティティ（集約ルート）。顧客情報、住所、カード、商品一覧、配送情報、合計金額、注文日を保持する。MongoDBの `customerOrder` コレクションに永続化される |
| 注文明細 | Item | 注文に含まれる個別の商品明細。商品ID、数量、単価を持つ。Cartサービスでは同一商品の追加時に数量がインクリメントされる |
| カート | Cart | 顧客のショッピングカート。商品明細のリストを保持する。Cartサービスから `GET /carts/{customerId}/items` で取得される。Cartサービスでは `customerId` をキーとし、MongoDB に永続化される |
| 合計金額 | Total | 注文の合計金額（float型）。商品明細の数量 x 単価の合計に送料（4.99）を加算して算出される。決済サービスの上限値（デフォルト105）を超える場合、決済は拒否される |
| 送料 | Shipping Cost | 注文ごとに固定で加算される配送料金。現在は 4.99 で固定 |
| 注文日 | Order Date | 注文が作成された日時。注文作成時のシステム日時が自動設定される |
| 顧客ID | Customer ID | 注文に紐づく顧客の識別子。外部UserサービスのHATEOASリンク (`_links.self.href`) から正規表現 `[\w-]+$` で抽出される |
| 商品ID | Item ID | カタログ上の商品を識別するID。Item エンティティの `itemId` フィールドに対応する。Cartサービスでは `itemId` で同一商品を判定する |
| 注文リポジトリ | CustomerOrderRepository | 注文の永続化と検索を担うSpring Data MongoDBリポジトリ。REST APIとして `/orders` エンドポイントを自動公開する |
| 顧客ID検索 | findByCustomerId | 特定の顧客IDに紐づく注文一覧を検索するリポジトリメソッド。`/orders/search/customerId?custId=` で呼び出せる |

### 顧客 (Customer)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客 | Customer | 注文を行う顧客。名前（姓・名）、ユーザー名、住所リスト、カードリストを持つ。外部Userサービス (Go/go-kit) から `GET /customers/{id}` でHAL+JSON形式で取得される。Userサービス側ではMongoDBの `customers` コレクションに永続化され、`username` に一意インデックスが設定されている |
| 住所 | Address | 顧客の配送先住所。番地、通り、市区町村、郵便番号、国を含む。Userサービスでは `GET /addresses/{id}` で個別取得、`GET /customers/{id}/addresses` で顧客の全住所を取得可能。MongoDBの `addresses` コレクションに永続化される |
| カード | Card | 顧客の決済用クレジットカード情報。カード番号（longNum）、有効期限、セキュリティコード（CCV）を持つ。Userサービスでは `GET /cards/{id}` で個別取得可能。ログイン時にはカード番号がマスキングされる（末尾4桁以外は `*` に置換） |
| 名 | First Name | 顧客の名前（ファーストネーム）。Userサービスでの登録・バリデーション時に必須 |
| 姓 | Last Name | 顧客の姓（ラストネーム）。Userサービスでの登録・バリデーション時に必須 |
| ユーザー名 | Username | 顧客のログインユーザー名。Userサービスで一意制約が設定されている（MongoDB unique index）。登録・バリデーション時に必須 |
| パスワード | Password | 顧客のログインパスワード。Userサービスで SHA1 + Salt によるハッシュ化で保存される。JSON出力時は `-` タグで除外される |
| メールアドレス | Email | 顧客のメールアドレス。Userサービスで保持されるがJSON出力時は除外される |
| 番地 | Number | 住所の建物番号 |
| 通り | Street | 住所の通り名 |
| 市区町村 | City | 住所の市区町村 |
| 郵便番号 | Postcode | 住所の郵便番号 |
| 国 | Country | 住所の国名 |
| カード番号 | Long Number | クレジットカードの番号（longNum フィールド）。Userサービスのログイン時にマスキングされる |
| 有効期限 | Expires | クレジットカードの有効期限 |
| セキュリティコード | CCV | クレジットカードのセキュリティコード |
| カートマージ | Cart Merge | Cartサービスの機能。セッションカートと顧客カートを統合する。`GET /carts/{customerId}/merge?sessionId={sessionId}` で実行 |

### 決済・配送 (Payment & Shipping)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 決済リクエスト | PaymentRequest | 決済サービスへの認可リクエスト。住所、カード、顧客情報、金額を含む。決済サービス側では `amount` のみを使用して認可判定を行う |
| 決済レスポンス | PaymentResponse | 決済サービスからの応答。認可結果（authorised）とメッセージを含む |
| 認可 | Authorised | 決済が承認されたかどうかを示すブール値。金額が上限値（デフォルト105）以下で `true`、超過で `false` となる |
| 決済上限額 | Decline Over Amount | 決済サービスが認可を拒否する金額の上限値。デフォルト105。起動パラメータ `-decline` で変更可能 |
| 配送 | Shipment | 配送情報を表す値オブジェクト。配送ID（UUID）と名前を持つ。Shippingサービスでは受信後にRabbitMQキューに投入される |
| 配送キュー | shipping-task | RabbitMQ のキュー名。Shippingサービスが配送リクエストを非同期処理するために使用する。TopicExchange `shipping-task-exchange` にバインドされている |
| 決済サービスURI | Payment URI | 決済サービスのエンドポイント。`http://payment{domain}/paymentAuth` の形式 |
| 配送サービスURI | Shipping URI | 配送サービスのエンドポイント。`http://shipping{domain}/shipping` の形式 |
| 決済拒否 | PaymentDeclinedException | 決済が拒否された場合にスローされる例外。HTTP 406 (NOT_ACCEPTABLE) を返す |
| 不正注文 | InvalidOrderException | 注文リクエストに必須情報（顧客、住所、カード、商品）が不足している場合の例外。HTTP 406 を返す |
| サーキットブレーカー | Circuit Breaker | 決済サービスに実装されたフォールトトレランス機構。Handy Breaker (閾値 0.2) で連続エラー時に回路を開く |
| 不正決済金額 | InvalidPaymentAmount | 決済金額が 0 以下の場合に決済サービスが返すエラー |

### インフラストラクチャ

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 新規注文リソース | NewOrderResource | 注文作成APIのリクエストボディ。顧客・住所・カード・商品の各URI（URL）を受け取る |
| 非同期取得サービス | AsyncGetService | 外部マイクロサービスへの非同期HTTP呼び出しを行うサービスクラス |
| ヘルスチェック | HealthCheck | サービスとデータベースの稼働状態を確認するための応答オブジェクト。各サービスが `/health` エンドポイントを公開 |
| タイムアウト | Timeout | 外部サービス呼び出しの待機上限時間。デフォルト5秒（`http.timeout` プロパティで設定可能）。Shippingサービスの RabbitMQ接続タイムアウトは 5000ms |
| HAL+JSON | HAL+JSON | Hypertext Application Language。Userサービスが返すレスポンス形式。`_links`, `_embedded` フィールドでリソース間のリンクを表現する |
| HATEOAS | HATEOAS | Hypermedia As The Engine Of Application State。Userサービスのレスポンスに含まれるリンク情報。注文サービスはこのリンクから顧客IDを抽出する |
| サービスディスカバリ | Service Discovery | `domain` プロパティにより外部サービスのホスト名を動的に構成する仕組み。Kubernetes環境では `.svc.cluster.local` 等を設定 |

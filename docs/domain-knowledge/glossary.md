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
  - "customer"
  - "payment-and-shipping"
---

# 用語集

> 最終更新: 2026-03-05T04:18:00Z

## コアドメイン

### 注文 (Ordering)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客注文 | CustomerOrder | 顧客が行った注文を表すルートエンティティ。顧客情報、住所、カード、商品一覧、配送情報、合計金額、注文日を保持する。MongoDBの `customerOrder` コレクションに永続化される |
| 注文明細 | Item | 注文に含まれる個別の商品明細。商品ID、数量、単価を持つ |
| カート | Cart | 顧客のショッピングカート。商品明細のリストを保持する。Cartサービスから取得される |
| 合計金額 | Total | 注文の合計金額（float型）。商品明細の数量 x 単価の合計に送料（4.99）を加算して算出される |
| 送料 | Shipping Cost | 注文ごとに固定で加算される配送料金。現在は 4.99 で固定 |
| 注文日 | Order Date | 注文が作成された日時。注文作成時のシステム日時が自動設定される |
| 顧客ID | Customer ID | 注文に紐づく顧客の識別子。外部Userサービスから取得したURLから解析される |
| 商品ID | Item ID | カタログ上の商品を識別するID。Item エンティティの `itemId` フィールドに対応する |
| 注文リポジトリ | CustomerOrderRepository | 注文の永続化と検索を担うSpring Data MongoDBリポジトリ。REST APIとして `/orders` エンドポイントを自動公開する |
| 顧客ID検索 | findByCustomerId | 特定の顧客IDに紐づく注文一覧を検索するリポジトリメソッド。`/orders/search/customerId?custId=` で呼び出せる |

### 顧客 (Customer)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 顧客 | Customer | 注文を行う顧客。名前（姓・名）、ユーザー名、住所リスト、カードリストを持つ。外部Userサービスから取得される |
| 住所 | Address | 顧客の配送先住所。番地、通り、市区町村、郵便番号、国を含む |
| カード | Card | 顧客の決済用クレジットカード情報。カード番号（longNum）、有効期限、セキュリティコード（CCV）を持つ |
| 名 | First Name | 顧客の名前（ファーストネーム） |
| 姓 | Last Name | 顧客の姓（ラストネーム） |
| ユーザー名 | Username | 顧客のログインユーザー名。顧客の一意性判定にも使用される |
| 番地 | Number | 住所の建物番号 |
| 通り | Street | 住所の通り名 |
| 市区町村 | City | 住所の市区町村 |
| 郵便番号 | Postcode | 住所の郵便番号 |
| 国 | Country | 住所の国名 |
| カード番号 | Long Number | クレジットカードの番号（longNum フィールド） |
| 有効期限 | Expires | クレジットカードの有効期限 |
| セキュリティコード | CCV | クレジットカードのセキュリティコード |

### 決済・配送 (Payment & Shipping)

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 決済リクエスト | PaymentRequest | 決済サービスへの認可リクエスト。住所、カード、顧客情報、金額を含む |
| 決済レスポンス | PaymentResponse | 決済サービスからの応答。認可結果（authorised）とメッセージを含む |
| 認可 | Authorised | 決済が承認されたかどうかを示すブール値。false の場合、注文は拒否される |
| 配送 | Shipment | 配送情報を表す値オブジェクト。配送ID（UUID）と名前を持つ |
| 決済サービスURI | Payment URI | 決済サービスのエンドポイント。`http://payment{domain}/paymentAuth` の形式 |
| 配送サービスURI | Shipping URI | 配送サービスのエンドポイント。`http://shipping{domain}/shipping` の形式 |
| 決済拒否 | PaymentDeclinedException | 決済が拒否された場合にスローされる例外。HTTP 406 (NOT_ACCEPTABLE) を返す |
| 不正注文 | InvalidOrderException | 注文リクエストに必須情報（顧客、住所、カード、商品）が不足している場合の例外。HTTP 406 を返す |

### インフラストラクチャ

| 用語 | 英語名 | 説明 |
|------|--------|------|
| 新規注文リソース | NewOrderResource | 注文作成APIのリクエストボディ。顧客・住所・カード・商品の各URI（URL）を受け取る |
| 非同期取得サービス | AsyncGetService | 外部マイクロサービスへの非同期HTTP呼び出しを行うサービスクラス |
| ヘルスチェック | HealthCheck | サービスとデータベースの稼働状態を確認するための応答オブジェクト |
| タイムアウト | Timeout | 外部サービス呼び出しの待機上限時間。デフォルト5秒（`http.timeout` プロパティで設定可能） |

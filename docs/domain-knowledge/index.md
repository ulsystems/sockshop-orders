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

# Domain Knowledge Index

> このドキュメントはコードベースから自動抽出されたドメイン知識です。
> 最終更新: 2026-03-05T04:18:00Z

## ドメイン全体像

sockshop-orders は、マイクロサービスデモアプリケーション「Sock Shop」の **注文サービス** である。靴下のECサイトにおいて、顧客からの注文を受け付け、決済・配送の連携を行い、注文情報をMongoDBに永続化する役割を担う。

本サービスは Spring Boot (1.4.4) + Spring Data REST で構築されており、以下の外部マイクロサービスと連携する:

- **User サービス**: 顧客情報・住所・カード情報の取得
- **Cart サービス**: カート内アイテム情報の取得
- **Payment サービス**: 決済認可の実行
- **Shipping サービス**: 配送の手配

注文作成時には、これらの外部サービスへの非同期HTTP呼び出しを行い、決済が承認された場合にのみ注文を確定・保存する。

## サブドメイン一覧

| サブドメイン | 概要 | 主要エンティティ |
|-------------|------|-----------------|
| 注文 (Ordering) | 注文の作成・永続化・検索を管理するコアドメイン | CustomerOrder, Item, Cart |
| 顧客 (Customer) | 顧客情報、住所、決済カード情報を表現する | Customer, Address, Card |
| 決済・配送 (Payment & Shipping) | 外部の決済・配送サービスとの連携を担う | PaymentRequest, PaymentResponse, Shipment |

## 詳細ドキュメント

- [用語集](./glossary.md)
- ドメイン詳細
  - [注文 (Ordering)](./domains/ordering.md)
  - [顧客 (Customer)](./domains/customer.md)
  - [決済・配送 (Payment & Shipping)](./domains/payment-and-shipping.md)

package works.weave.socks.orders.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.rest.webmvc.RepositoryRestController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import works.weave.socks.orders.config.OrdersConfigurationProperties;
import works.weave.socks.orders.entities.*;
import works.weave.socks.orders.repositories.CustomerOrderRepository;
import works.weave.socks.orders.repositories.ReservationRepository;
import works.weave.socks.orders.services.AsyncGetService;
import works.weave.socks.orders.values.CatalogueItem;
import works.weave.socks.orders.values.PaymentRequest;
import works.weave.socks.orders.values.PaymentResponse;

import java.io.IOException;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@RepositoryRestController
public class ReservationsController {
    private final Logger LOG = LoggerFactory.getLogger(getClass());

    @Autowired
    private OrdersConfigurationProperties config;

    @Autowired
    private AsyncGetService asyncGetService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private CustomerOrderRepository customerOrderRepository;

    @Value(value = "${http.timeout:5}")
    private long timeout;

    @RequestMapping(path = "/reservations/{id}/confirm", method = RequestMethod.POST)
    public
    @ResponseBody
    ResponseEntity<?> confirmReservation(@PathVariable String id) {
        try {
            LOG.info("Confirming reservation: " + id);

            Reservation reservation = reservationRepository.findOne(id);
            if (reservation == null) {
                throw new ReservationNotFoundException("Reservation not found: " + id);
            }

            if (reservation.getStatus() != ReservationStatus.WAITING) {
                throw new InvalidReservationException("Reservation is not in WAITING status: " + id);
            }

            List<Item> items = (List<Item>) reservation.getItems();

            // 在庫再チェック
            boolean hasStock = checkStock(items);
            if (!hasStock) {
                throw new OutOfStockException("Still out of stock for reservation: " + id);
            }

            // 決済処理
            float amount = calculateTotal(items);
            PaymentRequest paymentRequest = new PaymentRequest(
                    reservation.getAddress(),
                    reservation.getCard(),
                    reservation.getCustomer(),
                    amount);
            LOG.info("Sending payment request: " + paymentRequest);
            Future<PaymentResponse> paymentFuture = asyncGetService.postResource(
                    config.getPaymentUri(),
                    paymentRequest,
                    new ParameterizedTypeReference<PaymentResponse>() {
                    });
            PaymentResponse paymentResponse = paymentFuture.get(timeout, TimeUnit.SECONDS);
            LOG.info("Received payment response: " + paymentResponse);
            if (paymentResponse == null) {
                throw new PaymentDeclinedException("Unable to parse authorisation packet");
            }
            if (!paymentResponse.isAuthorised()) {
                throw new PaymentDeclinedException(paymentResponse.getMessage());
            }

            // 配送処理
            Future<Shipment> shipmentFuture = asyncGetService.postResource(config.getShippingUri(), new Shipment
                    (reservation.getCustomerId()), new ParameterizedTypeReference<Shipment>() {
            });

            // 注文作成
            CustomerOrder order = new CustomerOrder(
                    null,
                    reservation.getCustomerId(),
                    reservation.getCustomer(),
                    reservation.getAddress(),
                    reservation.getCard(),
                    items,
                    shipmentFuture.get(timeout, TimeUnit.SECONDS),
                    Calendar.getInstance().getTime(),
                    amount);
            LOG.debug("Created order from reservation: " + order.toString());

            CustomerOrder savedOrder = customerOrderRepository.save(order);
            LOG.debug("Saved order: " + savedOrder);

            // 予約ステータスを更新
            reservation.setStatus(ReservationStatus.CONVERTED);
            reservationRepository.save(reservation);
            LOG.info("Reservation converted to order: " + id);

            return ResponseEntity.status(HttpStatus.CREATED).body(savedOrder);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Unable to confirm reservation due to timeout from one of the services.", e);
        } catch (InterruptedException | IOException | ExecutionException e) {
            throw new IllegalStateException("Unable to confirm reservation due to unspecified IO error.", e);
        }
    }

    private float calculateTotal(List<Item> items) {
        float amount = 0F;
        float shipping = 4.99F;
        amount += items.stream().mapToDouble(i -> i.getQuantity() * i.getUnitPrice()).sum();
        amount += shipping;
        return amount;
    }

    private boolean checkStock(List<Item> items) throws InterruptedException, ExecutionException, TimeoutException, IOException {
        Map<String, Integer> itemQuantities = new HashMap<>();
        for (Item item : items) {
            String itemId = item.getItemId();
            itemQuantities.put(itemId, itemQuantities.getOrDefault(itemId, 0) + item.getQuantity());
        }

        for (Map.Entry<String, Integer> entry : itemQuantities.entrySet()) {
            String itemId = entry.getKey();
            int requestedQuantity = entry.getValue();

            LOG.debug("Checking stock for item: " + itemId + ", requested quantity: " + requestedQuantity);

            Future<CatalogueItem> catalogueItemFuture = asyncGetService.getData(
                    config.getCatalogueItemUri(itemId),
                    new ParameterizedTypeReference<CatalogueItem>() {
                    });

            CatalogueItem catalogueItem = catalogueItemFuture.get(timeout, TimeUnit.SECONDS);
            LOG.debug("Received catalogue item: " + catalogueItem);

            if (catalogueItem == null) {
                LOG.info("Item not found in catalogue: " + itemId);
                return false;
            }

            if (catalogueItem.getCount() < requestedQuantity) {
                LOG.info("Insufficient stock for item: " + itemId +
                        ". Requested: " + requestedQuantity + ", Available: " + catalogueItem.getCount());
                return false;
            }
        }
        LOG.debug("Stock validation passed for all items");
        return true;
    }

    @ResponseStatus(value = HttpStatus.NOT_FOUND)
    public class ReservationNotFoundException extends IllegalStateException {
        public ReservationNotFoundException(String s) {
            super(s);
        }
    }

    @ResponseStatus(value = HttpStatus.BAD_REQUEST)
    public class InvalidReservationException extends IllegalStateException {
        public InvalidReservationException(String s) {
            super(s);
        }
    }

    @ResponseStatus(value = HttpStatus.CONFLICT)
    public class OutOfStockException extends IllegalStateException {
        public OutOfStockException(String s) {
            super(s);
        }
    }

    @ResponseStatus(value = HttpStatus.NOT_ACCEPTABLE)
    public class PaymentDeclinedException extends IllegalStateException {
        public PaymentDeclinedException(String s) {
            super(s);
        }
    }
}

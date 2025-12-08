package works.weave.socks.orders.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.rest.webmvc.RepositoryRestController;
import org.springframework.hateoas.Resource;
import org.springframework.hateoas.mvc.TypeReferences;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import works.weave.socks.orders.config.OrdersConfigurationProperties;
import works.weave.socks.orders.entities.*;
import works.weave.socks.orders.repositories.CustomerOrderRepository;
import works.weave.socks.orders.repositories.ReservationRepository;
import works.weave.socks.orders.resources.NewOrderResource;
import works.weave.socks.orders.services.AsyncGetService;
import works.weave.socks.orders.values.CatalogueItem;
import works.weave.socks.orders.values.PaymentRequest;
import works.weave.socks.orders.values.PaymentResponse;

import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


@RepositoryRestController
public class OrdersController {
    private final Logger LOG = LoggerFactory.getLogger(getClass());

    @Autowired
    private OrdersConfigurationProperties config;

    @Autowired
    private AsyncGetService asyncGetService;

    @Autowired
    private CustomerOrderRepository customerOrderRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @Value(value = "${http.timeout:5}")
    private long timeout;

    @RequestMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE, method = RequestMethod.POST)
    public
    @ResponseBody
    ResponseEntity<?> newOrder(@RequestBody NewOrderResource item) {
        try {

            if (item.address == null || item.customer == null || item.card == null || item.items == null) {
                throw new InvalidOrderException("Invalid order request. Order requires customer, address, card and items.");
            }


            LOG.debug("Starting calls");
            Future<Resource<Address>> addressFuture = asyncGetService.getResource(item.address, new TypeReferences
                    .ResourceType<Address>() {
            });
            Future<Resource<Customer>> customerFuture = asyncGetService.getResource(item.customer, new TypeReferences
                    .ResourceType<Customer>() {
            });
            Future<Resource<Card>> cardFuture = asyncGetService.getResource(item.card, new TypeReferences
                    .ResourceType<Card>() {
            });
            Future<List<Item>> itemsFuture = asyncGetService.getDataList(item.items, new
                    ParameterizedTypeReference<List<Item>>() {
            });
            LOG.debug("End of calls.");

            List<Item> items = itemsFuture.get(timeout, TimeUnit.SECONDS);
            
            // 在庫チェック
            boolean hasStock = checkStock(items);
            
            String customerId = parseId(customerFuture.get(timeout, TimeUnit.SECONDS).getId().getHref());
            Customer customer = customerFuture.get(timeout, TimeUnit.SECONDS).getContent();
            Address address = addressFuture.get(timeout, TimeUnit.SECONDS).getContent();
            Card card = cardFuture.get(timeout, TimeUnit.SECONDS).getContent();
            
            if (!hasStock) {
                // 在庫無し: 予約を作成
                LOG.info("Stock not available, creating reservation for customer: " + customerId);
                Reservation reservation = new Reservation(
                        null,
                        customerId,
                        customer,
                        address,
                        card,
                        items,
                        Calendar.getInstance().getTime(),
                        ReservationStatus.WAITING);
                Reservation savedReservation = reservationRepository.save(reservation);
                LOG.debug("Saved reservation: " + savedReservation);
                return ResponseEntity.status(HttpStatus.ACCEPTED).body(savedReservation);
            }
            
            // 在庫有り: 既存の注文処理
            float amount = calculateTotal(items);

            // Call payment service to make sure they've paid
            PaymentRequest paymentRequest = new PaymentRequest(
                    address,
                    card,
                    customer,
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

            // Ship
            Future<Shipment> shipmentFuture = asyncGetService.postResource(config.getShippingUri(), new Shipment
                    (customerId), new ParameterizedTypeReference<Shipment>() {
            });

            CustomerOrder order = new CustomerOrder(
                    null,
                    customerId,
                    customer,
                    address,
                    card,
                    items,
                    shipmentFuture.get(timeout, TimeUnit.SECONDS),
                    Calendar.getInstance().getTime(),
                    amount);
            LOG.debug("Received data: " + order.toString());

            CustomerOrder savedOrder = customerOrderRepository.save(order);
            LOG.debug("Saved order: " + savedOrder);

            return ResponseEntity.status(HttpStatus.CREATED).body(savedOrder);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Unable to create order due to timeout from one of the services.", e);
        } catch (InterruptedException | IOException | ExecutionException e) {
            throw new IllegalStateException("Unable to create order due to unspecified IO error.", e);
        }
    }

    private String parseId(String href) {
        Pattern idPattern = Pattern.compile("[\\w-]+$");
        Matcher matcher = idPattern.matcher(href);
        if (!matcher.find()) {
            throw new IllegalStateException("Could not parse user ID from: " + href);
        }
        return matcher.group(0);
    }

//    TODO: Add link to shipping
//    @RequestMapping(method = RequestMethod.GET, value = "/orders")
//    public @ResponseBody
//    ResponseEntity<?> getOrders() {
//        List<CustomerOrder> customerOrders = customerOrderRepository.findAll();
//
//        Resources<CustomerOrder> resources = new Resources<>(customerOrders);
//
//        resources.forEach(r -> r);
//
//        resources.add(linkTo(methodOn(ShippingController.class, CustomerOrder.getShipment::ge)).withSelfRel());
//
//        // add other links as needed
//
//        return ResponseEntity.ok(resources);
//    }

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

    @ResponseStatus(value = HttpStatus.NOT_ACCEPTABLE)
    public class PaymentDeclinedException extends IllegalStateException {
        public PaymentDeclinedException(String s) {
            super(s);
        }
    }

    @ResponseStatus(value = HttpStatus.NOT_ACCEPTABLE)
    public class InvalidOrderException extends IllegalStateException {
        public InvalidOrderException(String s) {
            super(s);
        }
    }

    @ResponseStatus(value = HttpStatus.CONFLICT)
    public class OutOfStockException extends IllegalStateException {
        public OutOfStockException(String s) {
            super(s);
        }
    }
}

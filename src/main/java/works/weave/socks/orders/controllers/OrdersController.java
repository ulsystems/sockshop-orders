package works.weave.socks.orders.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.rest.webmvc.RepositoryRestController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import works.weave.socks.orders.entities.*;
import works.weave.socks.orders.repositories.CustomerOrderRepository;
import works.weave.socks.orders.resources.NewOrderResource;
import works.weave.socks.orders.values.PaymentResponse;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;


@RepositoryRestController
public class OrdersController {
    private final Logger LOG = LoggerFactory.getLogger(getClass());

    @Autowired
    private CustomerOrderRepository customerOrderRepository;

    @ResponseStatus(HttpStatus.CREATED)
    @RequestMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE, method = RequestMethod.POST)
    public
    @ResponseBody
    CustomerOrder newOrder(@RequestBody NewOrderResource item) {

        if (item.address == null || item.customer == null || item.card == null || item.items == null) {
            throw new InvalidOrderException("Invalid order request. Order requires customer, address, card and items.");
        }

        LOG.debug("Creating order with stub data (no external service calls)");

        // Stub address
        Address address = new Address("1", "123", "Main Street", "Springfield", "12345", "US");

        // Stub customer
        Customer customer = new Customer("stub-customer-id", "John", "Doe", "johndoe", new ArrayList<>(), new ArrayList<>());
        String customerId = customer.getId();

        // Stub card
        Card card = new Card("stub-card-id", "0000-0000-0000-0000", "01/30", "000");

        // Stub items list
        List<Item> items = new ArrayList<>();

        float amount = calculateTotal(items);

        // Stub payment response (always authorised)
        PaymentResponse paymentResponse = new PaymentResponse(true, "Payment authorised");
        LOG.info("Stub payment response: " + paymentResponse);

        // Stub shipment
        Shipment shipment = new Shipment(customerId);
        LOG.info("Stub shipment: " + shipment);

        CustomerOrder order = new CustomerOrder(
                null,
                customerId,
                customer,
                address,
                card,
                items,
                shipment,
                Calendar.getInstance().getTime(),
                amount);
        LOG.debug("Constructed order: " + order.toString());

        CustomerOrder savedOrder = customerOrderRepository.save(order);
        LOG.debug("Saved order: " + savedOrder);

        return savedOrder;
    }

    private float calculateTotal(List<Item> items) {
        float amount = 0F;
        float shipping = 4.99F;
        amount += items.stream().mapToDouble(i -> i.getQuantity() * i.getUnitPrice()).sum();
        amount += shipping;
        return amount;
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
}

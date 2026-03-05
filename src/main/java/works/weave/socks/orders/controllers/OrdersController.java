package works.weave.socks.orders.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.rest.webmvc.RepositoryRestController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import works.weave.socks.orders.entities.CustomerOrder;
import works.weave.socks.orders.entities.Item;
import works.weave.socks.orders.entities.Shipment;
import works.weave.socks.orders.repositories.CustomerOrderRepository;
import works.weave.socks.orders.resources.NewOrderResource;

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

        LOG.debug("Processing order with direct data");

        // Calculate total from items
        float amount = calculateTotal(item.items);

        // Extract customer ID from the customer object (or generate one if not present)
        String customerId = item.customer.getId();
        if (customerId == null || customerId.isEmpty()) {
            customerId = "customer-" + System.currentTimeMillis();
        }

        // Create a default shipment (payment is assumed authorized, no external call)
        Shipment shipment = new Shipment(customerId);

        // Create the order with data directly from the request
        CustomerOrder order = new CustomerOrder(
                null,
                customerId,
                item.customer,
                item.address,
                item.card,
                item.items,
                shipment,
                Calendar.getInstance().getTime(),
                amount);
        LOG.debug("Created order: " + order.toString());

        // Save order to MongoDB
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
    public class InvalidOrderException extends IllegalStateException {
        public InvalidOrderException(String s) {
            super(s);
        }
    }
}

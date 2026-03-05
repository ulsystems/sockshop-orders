package works.weave.socks.orders.resources;

import works.weave.socks.orders.entities.Address;
import works.weave.socks.orders.entities.Card;
import works.weave.socks.orders.entities.Customer;
import works.weave.socks.orders.entities.Item;

import java.util.List;

public class NewOrderResource {
    public Customer customer;
    public Address address;
    public Card card;
    public List<Item> items;
}

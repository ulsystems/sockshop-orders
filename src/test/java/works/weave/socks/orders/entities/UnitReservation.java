package works.weave.socks.orders.entities;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.junit.Assert.assertThat;

public class UnitReservation {

    @Test
    public void testDefaultConstructor() {
        Reservation reservation = new Reservation();
        assertThat(reservation.getId(), is(nullValue()));
        assertThat(reservation.getCustomerId(), is(nullValue()));
        assertThat(reservation.getCustomer(), is(nullValue()));
        assertThat(reservation.getAddress(), is(nullValue()));
        assertThat(reservation.getCard(), is(nullValue()));
        assertThat(reservation.getItems(), is(nullValue()));
        assertThat(reservation.getCreatedAt(), is(notNullValue()));
        assertThat(reservation.getStatus(), is(equalTo(ReservationStatus.WAITING)));
    }

    @Test
    public void testParameterizedConstructor() {
        String id = "res-123";
        String customerId = "cust-456";
        Customer customer = new Customer();
        Address address = new Address();
        Card card = new Card();
        List<Item> items = new ArrayList<>();
        Date createdAt = new Date();
        ReservationStatus status = ReservationStatus.WAITING;

        Reservation reservation = new Reservation(id, customerId, customer, address, card, items, createdAt, status);

        assertThat(reservation.getId(), is(equalTo(id)));
        assertThat(reservation.getCustomerId(), is(equalTo(customerId)));
        assertThat(reservation.getCustomer(), is(equalTo(customer)));
        assertThat(reservation.getAddress(), is(equalTo(address)));
        assertThat(reservation.getCard(), is(equalTo(card)));
        assertThat(reservation.getItems(), is(equalTo(items)));
        assertThat(reservation.getCreatedAt(), is(equalTo(createdAt)));
        assertThat(reservation.getStatus(), is(equalTo(status)));
    }

    @Test
    public void testSettersAndGetters() {
        Reservation reservation = new Reservation();

        String id = "res-789";
        String customerId = "cust-012";
        Customer customer = new Customer();
        Address address = new Address();
        Card card = new Card();
        List<Item> items = new ArrayList<>();
        Date createdAt = new Date();
        ReservationStatus status = ReservationStatus.CONVERTED;

        reservation.setId(id);
        reservation.setCustomerId(customerId);
        reservation.setCustomer(customer);
        reservation.setAddress(address);
        reservation.setCard(card);
        reservation.setItems(items);
        reservation.setCreatedAt(createdAt);
        reservation.setStatus(status);

        assertThat(reservation.getId(), is(equalTo(id)));
        assertThat(reservation.getCustomerId(), is(equalTo(customerId)));
        assertThat(reservation.getCustomer(), is(equalTo(customer)));
        assertThat(reservation.getAddress(), is(equalTo(address)));
        assertThat(reservation.getCard(), is(equalTo(card)));
        assertThat(reservation.getItems(), is(equalTo(items)));
        assertThat(reservation.getCreatedAt(), is(equalTo(createdAt)));
        assertThat(reservation.getStatus(), is(equalTo(status)));
    }

    @Test
    public void testToString() {
        Reservation reservation = new Reservation();
        reservation.setId("res-test");
        reservation.setCustomerId("cust-test");
        reservation.setStatus(ReservationStatus.WAITING);

        String result = reservation.toString();

        assertThat(result.contains("res-test"), is(true));
        assertThat(result.contains("cust-test"), is(true));
        assertThat(result.contains("WAITING"), is(true));
    }

    @Test
    public void testReservationStatusValues() {
        assertThat(ReservationStatus.WAITING, is(notNullValue()));
        assertThat(ReservationStatus.CONVERTED, is(notNullValue()));
        assertThat(ReservationStatus.CANCELLED, is(notNullValue()));
        assertThat(ReservationStatus.values().length, is(equalTo(3)));
    }

    @Test
    public void testStatusTransition() {
        Reservation reservation = new Reservation();
        assertThat(reservation.getStatus(), is(equalTo(ReservationStatus.WAITING)));

        reservation.setStatus(ReservationStatus.CONVERTED);
        assertThat(reservation.getStatus(), is(equalTo(ReservationStatus.CONVERTED)));

        reservation.setStatus(ReservationStatus.CANCELLED);
        assertThat(reservation.getStatus(), is(equalTo(ReservationStatus.CANCELLED)));
    }
}

package works.weave.socks.orders.controllers;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.ResponseEntity;
import works.weave.socks.orders.entities.CustomerOrder;
import works.weave.socks.orders.repositories.CustomerOrderRepository;

import java.text.SimpleDateFormat;
import java.util.*;

import static org.hamcrest.CoreMatchers.*;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.Assert.*;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.class)
public class UnitAdvancedSearchTest {

    @Mock
    private CustomerOrderRepository customerOrderRepository;

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private OrdersController ordersController;

    private SimpleDateFormat isoFormat;
    private List<CustomerOrder> testOrders;

    @Before
    public void setUp() throws Exception {
        isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");
        isoFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

        testOrders = new ArrayList<>();

        CustomerOrder order1 = new CustomerOrder();
        order1.setId("order-1");
        order1.setCustomerId("cust-123");
        order1.setDate(isoFormat.parse("2025-01-15T10:00:00.000Z"));
        order1.setTotal(25.50f);
        testOrders.add(order1);

        CustomerOrder order2 = new CustomerOrder();
        order2.setId("order-2");
        order2.setCustomerId("cust-123");
        order2.setDate(isoFormat.parse("2025-02-20T14:30:00.000Z"));
        order2.setTotal(99.99f);
        testOrders.add(order2);

        CustomerOrder order3 = new CustomerOrder();
        order3.setId("order-3");
        order3.setCustomerId("cust-123");
        order3.setDate(isoFormat.parse("2025-03-10T08:00:00.000Z"));
        order3.setTotal(150.00f);
        testOrders.add(order3);
    }

    @Test
    public void testSearchByCustomerIdOnly() throws Exception {
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(testOrders);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(3));
    }

    @Test
    public void testSearchByCustomerIdReturnsEmptyForUnknown() throws Exception {
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(Collections.emptyList());

        ResponseEntity<?> response = ordersController.advancedSearch(
                "unknown-customer", null, null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(0));
    }

    @Test
    public void testSearchWithDateRange() throws Exception {
        List<CustomerOrder> filtered = Collections.singletonList(testOrders.get(1));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", "2025-02-01T00:00:00.000Z", "2025-02-28T23:59:59.000Z",
                null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(1));
    }

    @Test
    public void testSearchWithStartDateOnly() throws Exception {
        List<CustomerOrder> filtered = Arrays.asList(testOrders.get(1), testOrders.get(2));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", "2025-02-01T00:00:00.000Z", null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(2));
    }

    @Test
    public void testSearchWithEndDateOnly() throws Exception {
        List<CustomerOrder> filtered = Arrays.asList(testOrders.get(0), testOrders.get(1));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, "2025-02-28T23:59:59.000Z", null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(2));
    }

    @Test
    public void testSearchWithAmountRange() throws Exception {
        List<CustomerOrder> filtered = Collections.singletonList(testOrders.get(1));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, 50.00f, 100.00f, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(1));
    }

    @Test
    public void testSearchWithMinAmountOnly() throws Exception {
        List<CustomerOrder> filtered = Collections.singletonList(testOrders.get(2));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, 100.00f, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(1));
    }

    @Test
    public void testSearchWithMaxAmountOnly() throws Exception {
        List<CustomerOrder> filtered = Collections.singletonList(testOrders.get(0));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, null, 30.00f, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(1));
    }

    @Test
    public void testSearchWithDateAndAmountCombined() throws Exception {
        List<CustomerOrder> filtered = Arrays.asList(testOrders.get(1), testOrders.get(2));
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(filtered);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", "2025-01-01T00:00:00.000Z", "2025-12-31T23:59:59.000Z",
                50.00f, 200.00f, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        List<?> orders = extractCustomerOrders(body);
        assertThat(orders, hasSize(2));
    }

    @Test
    public void testSearchWithoutCustIdReturnsBadRequest() throws Exception {
        ResponseEntity<?> response = ordersController.advancedSearch(
                null, null, null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(400));
    }

    @Test
    public void testSearchWithEmptyCustIdReturnsBadRequest() throws Exception {
        ResponseEntity<?> response = ordersController.advancedSearch(
                "", null, null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(400));
    }

    @Test
    public void testSearchWithInvalidDateFormatReturnsBadRequest() throws Exception {
        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", "not-a-date", null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(400));
    }

    @Test
    public void testSearchWithInvalidEndDateFormatReturnsBadRequest() throws Exception {
        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, "invalid-date", null, null, "date");

        assertThat(response.getStatusCodeValue(), is(400));
    }

    @Test
    public void testSearchWithInvalidAmountRangeReturnsBadRequest() throws Exception {
        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, 100.00f, 50.00f, "date");

        assertThat(response.getStatusCodeValue(), is(400));
    }

    @Test
    public void testSearchResponseContainsEmbeddedStructure() throws Exception {
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(testOrders);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, null, null, "date");

        assertThat(response.getStatusCodeValue(), is(200));
        Map<String, Object> body = extractBody(response);
        assertThat(body.containsKey("_embedded"), is(true));
        Map<String, Object> embedded = (Map<String, Object>) body.get("_embedded");
        assertThat(embedded.containsKey("customerOrders"), is(true));
    }

    @Test
    public void testSearchDefaultSortIsDate() throws Exception {
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(testOrders);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, null, null, null);

        assertThat(response.getStatusCodeValue(), is(200));
        verify(mongoTemplate).find(any(), eq(CustomerOrder.class));
    }

    @Test
    public void testSearchWithSortByTotal() throws Exception {
        when(mongoTemplate.find(any(), eq(CustomerOrder.class))).thenReturn(testOrders);

        ResponseEntity<?> response = ordersController.advancedSearch(
                "cust-123", null, null, null, null, "total,desc");

        assertThat(response.getStatusCodeValue(), is(200));
        verify(mongoTemplate).find(any(), eq(CustomerOrder.class));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractBody(ResponseEntity<?> response) {
        return (Map<String, Object>) response.getBody();
    }

    @SuppressWarnings("unchecked")
    private List<?> extractCustomerOrders(Map<String, Object> body) {
        Map<String, Object> embedded = (Map<String, Object>) body.get("_embedded");
        return (List<?>) embedded.get("customerOrders");
    }
}

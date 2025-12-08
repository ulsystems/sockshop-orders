package works.weave.socks.orders.values;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class UnitCatalogueItem {

    @Test
    public void testDefaultConstructor() {
        CatalogueItem item = new CatalogueItem();
        assertNull(item.getId());
        assertNull(item.getName());
        assertNull(item.getDescription());
        assertNull(item.getImageUrl());
        assertEquals(0.0f, item.getPrice(), 0.001f);
        assertEquals(0, item.getCount());
        assertNull(item.getTag());
    }

    @Test
    public void testParameterizedConstructor() {
        String id = "item-1";
        String name = "Test Item";
        String description = "Test Description";
        List<String> imageUrl = Arrays.asList("http://example.com/image1.jpg", "http://example.com/image2.jpg");
        float price = 19.99f;
        int count = 10;
        List<String> tag = Arrays.asList("tag1", "tag2");

        CatalogueItem item = new CatalogueItem(id, name, description, imageUrl, price, count, tag);

        assertEquals(id, item.getId());
        assertEquals(name, item.getName());
        assertEquals(description, item.getDescription());
        assertEquals(imageUrl, item.getImageUrl());
        assertEquals(price, item.getPrice(), 0.001f);
        assertEquals(count, item.getCount());
        assertEquals(tag, item.getTag());
    }

    @Test
    public void testSettersAndGetters() {
        CatalogueItem item = new CatalogueItem();

        String id = "item-2";
        item.setId(id);
        assertEquals(id, item.getId());

        String name = "Another Item";
        item.setName(name);
        assertEquals(name, item.getName());

        String description = "Another Description";
        item.setDescription(description);
        assertEquals(description, item.getDescription());

        List<String> imageUrl = Arrays.asList("http://example.com/image3.jpg");
        item.setImageUrl(imageUrl);
        assertEquals(imageUrl, item.getImageUrl());

        float price = 29.99f;
        item.setPrice(price);
        assertEquals(price, item.getPrice(), 0.001f);

        int count = 5;
        item.setCount(count);
        assertEquals(count, item.getCount());

        List<String> tag = Arrays.asList("tag3");
        item.setTag(tag);
        assertEquals(tag, item.getTag());
    }

    @Test
    public void testToString() {
        String id = "item-3";
        String name = "ToString Item";
        String description = "ToString Description";
        List<String> imageUrl = Arrays.asList("http://example.com/image4.jpg");
        float price = 9.99f;
        int count = 3;
        List<String> tag = Arrays.asList("tag4");

        CatalogueItem item = new CatalogueItem(id, name, description, imageUrl, price, count, tag);
        String result = item.toString();

        assertTrue(result.contains(id));
        assertTrue(result.contains(name));
        assertTrue(result.contains(description));
        assertTrue(result.contains(String.valueOf(price)));
        assertTrue(result.contains(String.valueOf(count)));
    }

    @Test
    public void testCountForStockValidation() {
        CatalogueItem item = new CatalogueItem();
        
        item.setCount(10);
        assertTrue(item.getCount() >= 5);
        
        item.setCount(3);
        assertFalse(item.getCount() >= 5);
        
        item.setCount(5);
        assertTrue(item.getCount() >= 5);
    }

    @Test
    public void testZeroCount() {
        CatalogueItem item = new CatalogueItem();
        item.setCount(0);
        assertEquals(0, item.getCount());
        assertFalse(item.getCount() > 0);
    }
}

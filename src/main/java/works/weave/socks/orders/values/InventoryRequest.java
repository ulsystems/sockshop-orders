package works.weave.socks.orders.values;

import java.util.List;

public class InventoryRequest {
    private List<ItemInventoryRequest> items;

    public InventoryRequest() {
    }

    public InventoryRequest(List<ItemInventoryRequest> items) {
        this.items = items;
    }

    @Override
    public String toString() {
        return "InventoryRequest{" +
                "items=" + items +
                '}';
    }

    public List<ItemInventoryRequest> getItems() {
        return items;
    }

    public void setItems(List<ItemInventoryRequest> items) {
        this.items = items;
    }

    public static class ItemInventoryRequest {
        private String itemId;
        private int quantity;

        public ItemInventoryRequest() {
        }

        public ItemInventoryRequest(String itemId, int quantity) {
            this.itemId = itemId;
            this.quantity = quantity;
        }

        @Override
        public String toString() {
            return "ItemInventoryRequest{" +
                    "itemId='" + itemId + '\'' +
                    ", quantity=" + quantity +
                    '}';
        }

        public String getItemId() {
            return itemId;
        }

        public void setItemId(String itemId) {
            this.itemId = itemId;
        }

        public int getQuantity() {
            return quantity;
        }

        public void setQuantity(int quantity) {
            this.quantity = quantity;
        }
    }
}

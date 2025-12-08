package works.weave.socks.orders.values;

import java.util.List;

public class InventoryResponse {
    private List<ItemInventoryResponse> items;

    public InventoryResponse() {
    }

    public InventoryResponse(List<ItemInventoryResponse> items) {
        this.items = items;
    }

    @Override
    public String toString() {
        return "InventoryResponse{" +
                "items=" + items +
                '}';
    }

    public List<ItemInventoryResponse> getItems() {
        return items;
    }

    public void setItems(List<ItemInventoryResponse> items) {
        this.items = items;
    }

    public boolean isAllAvailable() {
        if (items == null || items.isEmpty()) {
            return false;
        }
        return items.stream().allMatch(ItemInventoryResponse::isAvailable);
    }

    public boolean isAllReservable() {
        if (items == null || items.isEmpty()) {
            return false;
        }
        return items.stream().allMatch(item -> item.isAvailable() || item.isReservable());
    }

    public static class ItemInventoryResponse {
        private String itemId;
        private boolean available;
        private boolean reservable;
        private int availableQuantity;

        public ItemInventoryResponse() {
        }

        public ItemInventoryResponse(String itemId, boolean available, boolean reservable, int availableQuantity) {
            this.itemId = itemId;
            this.available = available;
            this.reservable = reservable;
            this.availableQuantity = availableQuantity;
        }

        @Override
        public String toString() {
            return "ItemInventoryResponse{" +
                    "itemId='" + itemId + '\'' +
                    ", available=" + available +
                    ", reservable=" + reservable +
                    ", availableQuantity=" + availableQuantity +
                    '}';
        }

        public String getItemId() {
            return itemId;
        }

        public void setItemId(String itemId) {
            this.itemId = itemId;
        }

        public boolean isAvailable() {
            return available;
        }

        public void setAvailable(boolean available) {
            this.available = available;
        }

        public boolean isReservable() {
            return reservable;
        }

        public void setReservable(boolean reservable) {
            this.reservable = reservable;
        }

        public int getAvailableQuantity() {
            return availableQuantity;
        }

        public void setAvailableQuantity(int availableQuantity) {
            this.availableQuantity = availableQuantity;
        }
    }
}

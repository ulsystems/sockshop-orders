package works.weave.socks.orders.values;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class StockResponse {
    private String itemId;
    private int stock;
    private boolean preOrderAvailable;

    public StockResponse() {
    }

    public StockResponse(String itemId, int stock, boolean preOrderAvailable) {
        this.itemId = itemId;
        this.stock = stock;
        this.preOrderAvailable = preOrderAvailable;
    }

    public String getItemId() {
        return itemId;
    }

    public void setItemId(String itemId) {
        this.itemId = itemId;
    }

    public int getStock() {
        return stock;
    }

    public void setStock(int stock) {
        this.stock = stock;
    }

    public boolean isPreOrderAvailable() {
        return preOrderAvailable;
    }

    public void setPreOrderAvailable(boolean preOrderAvailable) {
        this.preOrderAvailable = preOrderAvailable;
    }

    public boolean isInStock(int quantity) {
        return stock >= quantity;
    }

    @Override
    public String toString() {
        return "StockResponse{" +
                "itemId='" + itemId + '\'' +
                ", stock=" + stock +
                ", preOrderAvailable=" + preOrderAvailable +
                '}';
    }
}

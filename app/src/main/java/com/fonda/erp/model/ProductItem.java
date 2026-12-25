package com.fonda.erp.model;

public class ProductItem {
    public long id;
    public String sku;
    public String name;
    public String barcode;
    public long categoryId;
    public String categoryName;
    public String unit;
    public boolean allowFractional;
    public long costCents;
    public long priceCents;
    public long stockMilli;
    public long reorderLevelMilli;
    public boolean expiryControlled;
    public boolean isFavorite;
    public boolean active;
    public String nearestExpiry;
}

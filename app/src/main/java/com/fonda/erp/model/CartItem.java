package com.fonda.erp.model;

import com.fonda.erp.util.MoneyUtils;

public class CartItem {
    public long productId;
    public String sku;
    public String name;
    public String unit;
    public boolean allowFractional;
    public long qtyMilli;
    public long originalPriceCents;
    public long unitPriceCents;
    public long discountCents;
    public int discountBps;
    public String overrideReason;

    public long getGrossCents() {
        return MoneyUtils.multiplyQtyPrice(qtyMilli, unitPriceCents);
    }

    public long getEffectiveDiscountCents() {
        long gross = getGrossCents();
        if (discountBps > 0) {
            return MoneyUtils.applyPercentBps(gross, discountBps);
        }
        return Math.min(discountCents, gross);
    }

    public long getLineTotalCents() {
        return Math.max(0L, getGrossCents() - getEffectiveDiscountCents());
    }
}

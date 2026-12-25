package com.fonda.erp.printer;

public interface PrinterManager {
    class PrintResult {
        public final boolean success;
        public final String message;

        public PrintResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    PrintResult printReceiptForSale(long saleId, boolean isReprint);
    PrintResult printTestPage();
    PrintResult printRawBytes(byte[] data);
    boolean isConfigured();
    String getStatusLabel();
}

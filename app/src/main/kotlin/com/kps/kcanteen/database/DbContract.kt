package com.kps.kcanteen.database

/**
 * Single source of truth for table and column names plus CREATE statements.
 *
 * Money rule: every amount column stores PAISE as an INTEGER. Never store
 * rupees as REAL — 0.1 + 0.2 problems show up on a bill and the owner notices.
 */
object DbContract {

    const val TABLE_PROFILE  = "canteen_profile"
    const val TABLE_USER     = "app_user"
    const val TABLE_CATEGORY = "category"
    const val TABLE_ITEM     = "menu_item"
    const val TABLE_ORDER    = "orders"
    const val TABLE_ORDITEM  = "order_item"
    const val TABLE_BILL     = "bill"
    const val TABLE_PAYMENT  = "payment"
    const val TABLE_DAYCLOSE = "day_close"
    const val TABLE_PRINTER  = "printer_config"

    // ── canteen_profile (always exactly one row, id = 1) ───────────────────
    object Profile {
        const val ID          = "id"
        const val NAME        = "name"
        const val LOCAL_NAME  = "local_name"
        const val ADDRESS     = "address"
        const val PHONE       = "phone"
        const val EMAIL       = "email"
        const val GSTIN       = "gstin"
        const val FSSAI       = "fssai"
        const val LOGO_PATH   = "logo_path"
        const val FOOTER      = "footer_text"
        const val UPI_ID      = "upi_id"
        const val GST_MODE    = "gst_mode"          // NONE / REGULAR / COMPOSITION
        const val GST_RATE    = "gst_rate"          // percent x 100, e.g. 500 = 5%
        const val TAX_INCL    = "tax_inclusive"     // 0 / 1
        const val BILL_PREFIX = "bill_prefix"
        const val BILL_YEAR   = "bill_year"
        const val BILL_SEQ    = "bill_seq"
        const val DAY_CUTOFF  = "day_cutoff_hour"   // business date rolls over here
        const val SETUP_DONE  = "setup_done"
        const val ASK_PIN     = "ask_pin_on_open"   // 0 = open straight to Home
        const val DISC_LIMIT  = "discount_limit_bp" // percent x 100 a cashier may give

        const val CREATE = """
            CREATE TABLE $TABLE_PROFILE (
                $ID          INTEGER PRIMARY KEY,
                $NAME        TEXT NOT NULL DEFAULT '',
                $LOCAL_NAME  TEXT,
                $ADDRESS     TEXT,
                $PHONE       TEXT,
                $EMAIL       TEXT,
                $GSTIN       TEXT,
                $FSSAI       TEXT,
                $LOGO_PATH   TEXT,
                $FOOTER      TEXT    DEFAULT 'Thank you! Visit again',
                $UPI_ID      TEXT,
                $GST_MODE    TEXT    NOT NULL DEFAULT 'NONE',
                $GST_RATE    INTEGER NOT NULL DEFAULT 500,
                $TAX_INCL    INTEGER NOT NULL DEFAULT 0,
                $BILL_PREFIX TEXT    NOT NULL DEFAULT 'HC',
                $BILL_YEAR   INTEGER NOT NULL DEFAULT 0,
                $BILL_SEQ    INTEGER NOT NULL DEFAULT 0,
                $DAY_CUTOFF  INTEGER NOT NULL DEFAULT 5,
                $SETUP_DONE  INTEGER NOT NULL DEFAULT 0,
                $ASK_PIN     INTEGER NOT NULL DEFAULT 0,
                $DISC_LIMIT  INTEGER NOT NULL DEFAULT 1000
            )"""

        /** Added in schema v2. */
        val MIGRATE_V2 = listOf(
            "ALTER TABLE $TABLE_PROFILE ADD COLUMN $ASK_PIN INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE $TABLE_PROFILE ADD COLUMN $DISC_LIMIT INTEGER NOT NULL DEFAULT 1000"
        )
    }

    // ── app_user ───────────────────────────────────────────────────────────
    object User {
        const val ID         = "id"
        const val NAME       = "name"
        const val MOBILE     = "mobile"
        const val PIN_HASH   = "pin_hash"
        const val ROLE       = "role"               // OWNER / CASHIER
        const val ACTIVE     = "active"
        const val CREATED_AT = "created_at"

        const val CREATE = """
            CREATE TABLE $TABLE_USER (
                $ID         INTEGER PRIMARY KEY AUTOINCREMENT,
                $NAME       TEXT NOT NULL,
                $MOBILE     TEXT,
                $PIN_HASH   TEXT NOT NULL,
                $ROLE       TEXT NOT NULL DEFAULT 'CASHIER',
                $ACTIVE     INTEGER NOT NULL DEFAULT 1,
                $CREATED_AT INTEGER NOT NULL
            )"""
    }

    // ── category ───────────────────────────────────────────────────────────
    object Category {
        const val ID    = "id"
        const val NAME  = "name"
        const val SORT  = "sort_order"
        const val ACTIVE = "active"

        const val CREATE = """
            CREATE TABLE $TABLE_CATEGORY (
                $ID     INTEGER PRIMARY KEY AUTOINCREMENT,
                $NAME   TEXT NOT NULL,
                $SORT   INTEGER NOT NULL DEFAULT 0,
                $ACTIVE INTEGER NOT NULL DEFAULT 1
            )"""
    }

    // ── menu_item ──────────────────────────────────────────────────────────
    object Item {
        const val ID         = "id"
        const val CATEGORY   = "category_id"
        const val NAME       = "name"
        const val LOCAL_NAME = "local_name"
        const val SHORT_CODE = "short_code"
        const val PRICE      = "price"              // paise, full portion
        const val HALF_PRICE = "half_price"         // paise, 0 when no half
        const val HAS_HALF   = "has_half"
        const val IS_VEG     = "is_veg"
        const val AVAILABLE  = "available"
        const val OOS_DATE   = "out_of_stock_date"  // yyyy-MM-dd or NULL
        const val SORT       = "sort_order"
        const val BILLED     = "billed_once"        // blocks hard delete

        const val CREATE = """
            CREATE TABLE $TABLE_ITEM (
                $ID         INTEGER PRIMARY KEY AUTOINCREMENT,
                $CATEGORY   INTEGER NOT NULL,
                $NAME       TEXT NOT NULL,
                $LOCAL_NAME TEXT,
                $SHORT_CODE TEXT,
                $PRICE      INTEGER NOT NULL DEFAULT 0,
                $HALF_PRICE INTEGER NOT NULL DEFAULT 0,
                $HAS_HALF   INTEGER NOT NULL DEFAULT 0,
                $IS_VEG     INTEGER NOT NULL DEFAULT 1,
                $AVAILABLE  INTEGER NOT NULL DEFAULT 1,
                $OOS_DATE   TEXT,
                $SORT       INTEGER NOT NULL DEFAULT 0,
                $BILLED     INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY($CATEGORY) REFERENCES $TABLE_CATEGORY(id)
            )"""
    }

    // ── orders ─────────────────────────────────────────────────────────────
    object Order {
        const val ID        = "id"
        const val ORDER_NO  = "order_no"
        const val TYPE      = "order_type"          // DINE_IN / TAKEAWAY / ROOM
        const val TABLE_NO  = "table_no"
        const val ROOM_NO   = "room_no"
        const val STATUS    = "status"              // OPEN / BILLED / CANCELLED
        const val BIZ_DATE  = "business_date"
        const val NOTE      = "note"
        const val CREATED_BY = "created_by"
        const val CREATED_AT = "created_at"
        const val UPDATED_AT = "updated_at"

        const val CREATE = """
            CREATE TABLE $TABLE_ORDER (
                $ID         INTEGER PRIMARY KEY AUTOINCREMENT,
                $ORDER_NO   INTEGER NOT NULL DEFAULT 0,
                $TYPE       TEXT NOT NULL,
                $TABLE_NO   TEXT,
                $ROOM_NO    TEXT,
                $STATUS     TEXT NOT NULL DEFAULT 'OPEN',
                $BIZ_DATE   TEXT NOT NULL,
                $NOTE       TEXT,
                $CREATED_BY INTEGER NOT NULL DEFAULT 0,
                $CREATED_AT INTEGER NOT NULL,
                $UPDATED_AT INTEGER NOT NULL
            )"""
    }

    // ── order_item ─────────────────────────────────────────────────────────
    object OrderItem {
        const val ID       = "id"
        const val ORDER_ID = "order_id"
        const val ITEM_ID  = "item_id"
        const val NAME     = "item_name"            // copied, so old bills stay right
        const val LOCAL    = "item_local_name"
        const val PORTION  = "portion"              // FULL / HALF
        const val QTY      = "qty"
        const val RATE     = "rate"                 // paise
        const val NOTE     = "note"
        const val KOT_NO   = "kot_no"               // 0 = not sent to kitchen yet
        const val STATUS   = "status"               // ACTIVE / CANCELLED
        const val REASON   = "cancel_reason"
        const val CREATED_AT = "created_at"

        const val CREATE = """
            CREATE TABLE $TABLE_ORDITEM (
                $ID       INTEGER PRIMARY KEY AUTOINCREMENT,
                $ORDER_ID INTEGER NOT NULL,
                $ITEM_ID  INTEGER NOT NULL DEFAULT 0,
                $NAME     TEXT NOT NULL,
                $LOCAL    TEXT,
                $PORTION  TEXT NOT NULL DEFAULT 'FULL',
                $QTY      INTEGER NOT NULL DEFAULT 1,
                $RATE     INTEGER NOT NULL DEFAULT 0,
                $NOTE     TEXT,
                $KOT_NO   INTEGER NOT NULL DEFAULT 0,
                $STATUS   TEXT NOT NULL DEFAULT 'ACTIVE',
                $REASON   TEXT,
                $CREATED_AT INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY($ORDER_ID) REFERENCES $TABLE_ORDER(id) ON DELETE CASCADE
            )"""
    }

    // ── bill ───────────────────────────────────────────────────────────────
    object Bill {
        const val ID        = "id"
        const val BILL_NO   = "bill_no"
        const val ORDER_ID  = "order_id"
        const val BIZ_DATE  = "business_date"
        const val SUBTOTAL  = "subtotal"
        const val DISC_TYPE = "discount_type"       // NONE / AMOUNT / PERCENT
        const val DISC_VAL  = "discount_value"      // paise or percent x 100
        const val DISCOUNT  = "discount"            // paise actually taken off
        const val TAXABLE   = "taxable"
        const val CGST      = "cgst"
        const val SGST      = "sgst"
        const val ROUND_OFF = "round_off"
        const val TOTAL     = "total"
        const val GST_MODE  = "gst_mode"            // frozen at billing time
        const val GST_RATE  = "gst_rate"
        const val CUST_NAME = "customer_name"
        const val CUST_PHONE = "customer_mobile"
        const val STATUS    = "status"              // PAID / CANCELLED
        const val REASON    = "cancel_reason"
        const val PRINTS    = "print_count"
        const val LOCKED    = "locked"              // 1 after day close
        const val CREATED_BY = "created_by"
        const val CREATED_AT = "created_at"

        const val CREATE = """
            CREATE TABLE $TABLE_BILL (
                $ID         INTEGER PRIMARY KEY AUTOINCREMENT,
                $BILL_NO    TEXT NOT NULL,
                $ORDER_ID   INTEGER NOT NULL,
                $BIZ_DATE   TEXT NOT NULL,
                $SUBTOTAL   INTEGER NOT NULL DEFAULT 0,
                $DISC_TYPE  TEXT    NOT NULL DEFAULT 'NONE',
                $DISC_VAL   INTEGER NOT NULL DEFAULT 0,
                $DISCOUNT   INTEGER NOT NULL DEFAULT 0,
                $TAXABLE    INTEGER NOT NULL DEFAULT 0,
                $CGST       INTEGER NOT NULL DEFAULT 0,
                $SGST       INTEGER NOT NULL DEFAULT 0,
                $ROUND_OFF  INTEGER NOT NULL DEFAULT 0,
                $TOTAL      INTEGER NOT NULL DEFAULT 0,
                $GST_MODE   TEXT    NOT NULL DEFAULT 'NONE',
                $GST_RATE   INTEGER NOT NULL DEFAULT 0,
                $CUST_NAME  TEXT,
                $CUST_PHONE TEXT,
                $STATUS     TEXT    NOT NULL DEFAULT 'PAID',
                $REASON     TEXT,
                $PRINTS     INTEGER NOT NULL DEFAULT 0,
                $LOCKED     INTEGER NOT NULL DEFAULT 0,
                $CREATED_BY INTEGER NOT NULL DEFAULT 0,
                $CREATED_AT INTEGER NOT NULL
            )"""
    }

    // ── payment ────────────────────────────────────────────────────────────
    object Payment {
        const val ID      = "id"
        const val BILL_ID = "bill_id"
        const val MODE    = "mode"                  // CASH / UPI / CARD / ROOM / DUE
        const val AMOUNT  = "amount"
        const val TENDERED = "tendered"             // cash handed over, paise
        const val PAID_AT = "paid_at"

        const val CREATE = """
            CREATE TABLE $TABLE_PAYMENT (
                $ID       INTEGER PRIMARY KEY AUTOINCREMENT,
                $BILL_ID  INTEGER NOT NULL,
                $MODE     TEXT NOT NULL,
                $AMOUNT   INTEGER NOT NULL DEFAULT 0,
                $TENDERED INTEGER NOT NULL DEFAULT 0,
                $PAID_AT  INTEGER NOT NULL,
                FOREIGN KEY($BILL_ID) REFERENCES $TABLE_BILL(id) ON DELETE CASCADE
            )"""
    }

    // ── day_close ──────────────────────────────────────────────────────────
    object DayClose {
        const val BIZ_DATE  = "business_date"
        const val SALES     = "total_sales"
        const val BILLS     = "bill_count"
        const val CASH_EXP  = "cash_expected"
        const val CASH_ACT  = "cash_actual"
        const val DIFF      = "difference"
        const val CLOSED_BY = "closed_by"
        const val CLOSED_AT = "closed_at"

        const val CREATE = """
            CREATE TABLE $TABLE_DAYCLOSE (
                $BIZ_DATE  TEXT PRIMARY KEY,
                $SALES     INTEGER NOT NULL DEFAULT 0,
                $BILLS     INTEGER NOT NULL DEFAULT 0,
                $CASH_EXP  INTEGER NOT NULL DEFAULT 0,
                $CASH_ACT  INTEGER NOT NULL DEFAULT 0,
                $DIFF      INTEGER NOT NULL DEFAULT 0,
                $CLOSED_BY INTEGER NOT NULL DEFAULT 0,
                $CLOSED_AT INTEGER NOT NULL
            )"""
    }

    // ── printer_config (single row, id = 1) ────────────────────────────────
    object Printer {
        const val ID       = "id"
        const val TYPE     = "type"                 // NONE / BT / WIFI
        const val ADDRESS  = "address"              // MAC, or host:port
        const val NAME     = "name"
        const val WIDTH    = "paper_width"          // 58 or 80
        const val PRINT_KOT = "print_kot"
        const val COPIES   = "copies"

        const val CREATE = """
            CREATE TABLE $TABLE_PRINTER (
                $ID        INTEGER PRIMARY KEY,
                $TYPE      TEXT NOT NULL DEFAULT 'NONE',
                $ADDRESS   TEXT,
                $NAME      TEXT,
                $WIDTH     INTEGER NOT NULL DEFAULT 58,
                $PRINT_KOT INTEGER NOT NULL DEFAULT 0,
                $COPIES    INTEGER NOT NULL DEFAULT 1
            )"""
    }

    val INDEXES = listOf(
        "CREATE INDEX idx_item_cat    ON $TABLE_ITEM(${Item.CATEGORY})",
        "CREATE INDEX idx_ord_status  ON $TABLE_ORDER(${Order.STATUS})",
        "CREATE INDEX idx_ord_date    ON $TABLE_ORDER(${Order.BIZ_DATE})",
        "CREATE INDEX idx_oi_order    ON $TABLE_ORDITEM(${OrderItem.ORDER_ID})",
        "CREATE INDEX idx_bill_date   ON $TABLE_BILL(${Bill.BIZ_DATE})",
        "CREATE UNIQUE INDEX idx_bill_no ON $TABLE_BILL(${Bill.BILL_NO})",
        "CREATE INDEX idx_pay_bill    ON $TABLE_PAYMENT(${Payment.BILL_ID})"
    )
}

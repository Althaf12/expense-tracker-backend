-- An attachment is a receipt or a warranty card, and an expense can have products with a warranty end date.
-- Only a new table and a column with a default, so the version deployed before this keeps working.

ALTER TABLE expense_receipts ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'RECEIPT' AFTER user_id;

CREATE TABLE expense_warranties (
  warranty_id INT NOT NULL AUTO_INCREMENT,
  expenses_id INT UNSIGNED NOT NULL,
  user_id VARCHAR(100) NOT NULL,
  product VARCHAR(100) NOT NULL,
  end_date DATE NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (warranty_id),
  KEY expense_warranties_expense (expenses_id),
  KEY expense_warranties_user_end (user_id, end_date),
  CONSTRAINT expense_warranties_expense_fk FOREIGN KEY (expenses_id) REFERENCES expenses (expenses_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

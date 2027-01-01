-- The bank balance: bank_opening plus every income, minus every expense, plus every refund, whatever its month.
-- bank_opening starts at the value that keeps today's balance exactly as it is, so nobody's figures jump.
-- Only columns with defaults, so the version deployed before this keeps working.

ALTER TABLE users
    ADD COLUMN bank_opening DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    ADD COLUMN statement_ref VARCHAR(64) NULL DEFAULT NULL;

-- The statement line an entry came from, so that the same line is never added twice
ALTER TABLE expenses ADD COLUMN bank_ref VARCHAR(64) NULL DEFAULT NULL;
ALTER TABLE income ADD COLUMN bank_ref VARCHAR(64) NULL DEFAULT NULL;
-- The income that arrived for an estimate, so that the job on the 1st does not add it again
ALTER TABLE income_estimates ADD COLUMN received_income_id INT NULL DEFAULT NULL;

UPDATE users u SET u.bank_opening = COALESCE(u.current_closing_balance, 0)
    + IF(COALESCE((SELECT MAX(p.income_month) FROM user_preferences p WHERE p.user_id = u.user_id), 'P') = 'C', 0,
         COALESCE((SELECT SUM(i.amount) FROM income i WHERE i.user_id = u.user_id
                   AND i.received_date BETWEEN DATE_FORMAT(CURDATE(), '%Y-%m-01') AND LAST_DAY(CURDATE())), 0))
    - COALESCE((SELECT SUM(i.amount) FROM income i WHERE i.user_id = u.user_id AND i.received_date <= LAST_DAY(CURDATE())), 0)
    + COALESCE((SELECT SUM(e.expense_amount) FROM expenses e WHERE e.user_id = u.user_id AND e.expense_date <= LAST_DAY(CURDATE())), 0)
    - COALESCE((SELECT SUM(a.adjustment_amount) FROM expense_adjustments a WHERE a.user_id = u.user_id
                AND a.status = 'COMPLETED' AND a.adjustment_date <= LAST_DAY(CURDATE())), 0);

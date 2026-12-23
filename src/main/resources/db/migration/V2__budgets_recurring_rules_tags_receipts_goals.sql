-- Budgets, recurring expenses, category rules, tags, receipts and savings goals.
-- Only new tables, plus one column with a default on user_preferences, so the version deployed before this
-- keeps working against the same database.

CREATE TABLE budgets (
  budget_id INT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(100) NOT NULL,
  user_expense_category_id INT NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (budget_id),
  UNIQUE KEY budgets_user_category (user_id, user_expense_category_id),
  CONSTRAINT budgets_users_fk FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
  CONSTRAINT budgets_category_fk FOREIGN KEY (user_expense_category_id)
    REFERENCES user_expense_category (user_expense_category_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per budget, month and threshold (80 or 100): what stops a second email
CREATE TABLE budget_alerts (
  budget_id INT NOT NULL,
  alert_year SMALLINT NOT NULL,
  alert_month TINYINT NOT NULL,
  threshold SMALLINT NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (budget_id, alert_year, alert_month, threshold),
  CONSTRAINT budget_alerts_budget_fk FOREIGN KEY (budget_id) REFERENCES budgets (budget_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

ALTER TABLE user_preferences ADD COLUMN budget_email CHAR(1) NOT NULL DEFAULT 'Y';

CREATE TABLE recurring_expenses (
  recurring_id INT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(100) NOT NULL,
  name VARCHAR(100) NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  user_expense_category_id INT NOT NULL,
  frequency VARCHAR(10) NOT NULL,
  day_of_month TINYINT NULL,
  day_of_week TINYINT NULL,
  month_of_year TINYINT NULL,
  start_date DATE NOT NULL,
  end_date DATE NULL,
  active TINYINT(1) NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (recurring_id),
  KEY recurring_user (user_id),
  CONSTRAINT recurring_users_fk FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
  CONSTRAINT recurring_category_fk FOREIGN KEY (user_expense_category_id)
    REFERENCES user_expense_category (user_expense_category_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- One row per occurrence posted: never posts the same day twice. The expense may later be deleted.
CREATE TABLE recurring_postings (
  recurring_id INT NOT NULL,
  occurrence_date DATE NOT NULL,
  expenses_id INT UNSIGNED NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (recurring_id, occurrence_date),
  KEY recurring_postings_expense (expenses_id),
  CONSTRAINT recurring_postings_rule_fk FOREIGN KEY (recurring_id)
    REFERENCES recurring_expenses (recurring_id) ON DELETE CASCADE,
  CONSTRAINT recurring_postings_expense_fk FOREIGN KEY (expenses_id)
    REFERENCES expenses (expenses_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE category_rules (
  rule_id INT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(100) NOT NULL,
  keyword VARCHAR(50) NOT NULL,
  user_expense_category_id INT NOT NULL,
  learned TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (rule_id),
  UNIQUE KEY category_rules_user_keyword (user_id, keyword),
  CONSTRAINT category_rules_users_fk FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
  CONSTRAINT category_rules_category_fk FOREIGN KEY (user_expense_category_id)
    REFERENCES user_expense_category (user_expense_category_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE tags (
  tag_id INT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(100) NOT NULL,
  name VARCHAR(30) NOT NULL,
  PRIMARY KEY (tag_id),
  UNIQUE KEY tags_user_name (user_id, name),
  CONSTRAINT tags_users_fk FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE expense_tags (
  expenses_id INT UNSIGNED NOT NULL,
  tag_id INT NOT NULL,
  PRIMARY KEY (expenses_id, tag_id),
  KEY expense_tags_tag (tag_id),
  CONSTRAINT expense_tags_expense_fk FOREIGN KEY (expenses_id) REFERENCES expenses (expenses_id) ON DELETE CASCADE,
  CONSTRAINT expense_tags_tag_fk FOREIGN KEY (tag_id) REFERENCES tags (tag_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE expense_receipts (
  receipt_id INT NOT NULL AUTO_INCREMENT,
  expenses_id INT UNSIGNED NOT NULL,
  user_id VARCHAR(100) NOT NULL,
  content_type VARCHAR(40) NOT NULL,
  size_bytes INT NOT NULL,
  data MEDIUMBLOB NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (receipt_id),
  KEY expense_receipts_expense (expenses_id),
  CONSTRAINT expense_receipts_expense_fk FOREIGN KEY (expenses_id) REFERENCES expenses (expenses_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE savings_goals (
  goal_id INT NOT NULL AUTO_INCREMENT,
  user_id VARCHAR(100) NOT NULL,
  name VARCHAR(100) NOT NULL,
  target_amount DECIMAL(12,2) NOT NULL,
  target_date DATE NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (goal_id),
  KEY savings_goals_user (user_id),
  CONSTRAINT savings_goals_users_fk FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- A negative amount is money taken back out
CREATE TABLE goal_contributions (
  contribution_id INT NOT NULL AUTO_INCREMENT,
  goal_id INT NOT NULL,
  amount DECIMAL(12,2) NOT NULL,
  contribution_date DATE NOT NULL,
  note VARCHAR(100) NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (contribution_id),
  KEY goal_contributions_goal (goal_id),
  CONSTRAINT goal_contributions_goal_fk FOREIGN KEY (goal_id) REFERENCES savings_goals (goal_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

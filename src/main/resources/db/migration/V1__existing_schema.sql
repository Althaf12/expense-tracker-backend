-- The schema as it existed before Flyway (created by hand on the server).
-- Production baselines at version 1, so this file never runs there; it builds fresh test databases.

CREATE TABLE `expense_category` (
  `expense_category_id` int(11) NOT NULL AUTO_INCREMENT,
  `expense_category_name` varchar(100) NOT NULL,
  `last_update_tmstp` timestamp NOT NULL,
  PRIMARY KEY (`expense_category_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `planned_expenses` (
  `planned_expenses_id` int(11) NOT NULL AUTO_INCREMENT,
  `expense_name` varchar(100) DEFAULT NULL,
  `expense_category` varchar(100) DEFAULT NULL,
  `expense_amount` decimal(10,2) DEFAULT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`planned_expenses_id`),
  KEY `planned_expenses_user_expense_category_FK` (`expense_category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `users` (
  `user_id` varchar(100) NOT NULL,
  `status` varchar(10) NOT NULL,
  `last_seen_at` timestamp NOT NULL,
  `created_at` timestamp NOT NULL,
  `current_closing_balance` decimal(10,2) DEFAULT 0.00,
  `email` varchar(100) NOT NULL,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `income` (
  `income_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `source` varchar(100) NOT NULL DEFAULT 'Salary',
  `amount` decimal(10,2) NOT NULL,
  `received_date` date NOT NULL,
  `last_update_tmstp` timestamp NOT NULL,
  `month` varchar(20) NOT NULL,
  `year` year(4) NOT NULL,
  PRIMARY KEY (`income_id`),
  KEY `income_users_FK` (`user_id`),
  CONSTRAINT `income_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `income_estimates` (
  `income_estimates_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `source` varchar(100) NOT NULL DEFAULT 'Salary',
  `amount` decimal(10,2) NOT NULL,
  `received_date` date NOT NULL,
  `last_update_tmstp` timestamp NOT NULL,
  `month` varchar(20) NOT NULL,
  `year` year(4) NOT NULL,
  PRIMARY KEY (`income_estimates_id`),
  KEY `income_estimates_users_FK` (`user_id`),
  CONSTRAINT `income_estimates_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `monthly_balance` (
  `monthly_balance_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `year` year(4) DEFAULT NULL,
  `month` int(11) DEFAULT NULL,
  `opening_balance` decimal(10,2) DEFAULT NULL,
  `closing_balance` decimal(10,2) DEFAULT NULL,
  `created_tmstp` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`monthly_balance_id`),
  KEY `monthly_balance_users_FK` (`user_id`),
  CONSTRAINT `monthly_balance_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_credit_card_estimates` (
  `user_credit_card_estimates_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `card_name` varchar(100) NOT NULL,
  `expense_name` varchar(100) DEFAULT NULL,
  `amount` decimal(10,2) DEFAULT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`user_credit_card_estimates_id`),
  KEY `user_credit_card_estimates_FK` (`user_id`),
  CONSTRAINT `user_credit_card_estimates_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_expense_category` (
  `user_expense_category_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `user_expense_category_name` varchar(100) NOT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  `status` varchar(1) NOT NULL,
  PRIMARY KEY (`user_expense_category_id`),
  KEY `user_expense_category_users_FK` (`user_id`),
  CONSTRAINT `user_expense_category_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `expenses` (
  `expenses_id` int(10) unsigned NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `expense_name` varchar(100) DEFAULT NULL,
  `expense_amount` decimal(10,2) DEFAULT NULL,
  `user_expense_category_id` int(11) NOT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  `expense_date` date DEFAULT NULL,
  PRIMARY KEY (`expenses_id`),
  KEY `expenses_user_expense_category_FK` (`user_expense_category_id`),
  KEY `expenses_users_FK` (`user_id`),
  CONSTRAINT `expenses_user_expense_category_FK` FOREIGN KEY (`user_expense_category_id`) REFERENCES `user_expense_category` (`user_expense_category_id`),
  CONSTRAINT `expenses_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `expense_adjustments` (
  `expense_adjustments_id` int(11) NOT NULL AUTO_INCREMENT,
  `expenses_id` int(10) unsigned NOT NULL,
  `user_id` varchar(100) NOT NULL,
  `adjustment_type` varchar(20) NOT NULL,
  `adjustment_amount` decimal(10,2) NOT NULL,
  `adjustment_reason` varchar(100) DEFAULT NULL,
  `adjustment_date` date NOT NULL,
  `status` varchar(20) NOT NULL,
  `created_at` timestamp NOT NULL,
  `last_update_tmstp` timestamp NOT NULL,
  PRIMARY KEY (`expense_adjustments_id`),
  KEY `expense_adjustments_expenses_FK` (`expenses_id`),
  KEY `expense_adjustments_users_FK` (`user_id`),
  CONSTRAINT `expense_adjustments_expenses_FK` FOREIGN KEY (`expenses_id`) REFERENCES `expenses` (`expenses_id`),
  CONSTRAINT `expense_adjustments_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_expenses` (
  `user_expenses_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `user_expense_name` varchar(100) DEFAULT NULL,
  `user_expense_category_id` int(11) NOT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  `status` varchar(1) NOT NULL,
  `amount` decimal(10,2) DEFAULT NULL,
  `paid` varchar(1) NOT NULL DEFAULT 'N',
  PRIMARY KEY (`user_expenses_id`),
  KEY `user_expenses_user_expense_category_FK` (`user_expense_category_id`),
  KEY `user_expenses_users_FK` (`user_id`),
  CONSTRAINT `user_expenses_user_expense_category_FK` FOREIGN KEY (`user_expense_category_id`) REFERENCES `user_expense_category` (`user_expense_category_id`),
  CONSTRAINT `user_expenses_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_expenses_estimates` (
  `user_expenses_estimates_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `user_expense_name` varchar(100) DEFAULT NULL,
  `user_expense_category_id` int(11) NOT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  `status` varchar(1) NOT NULL,
  `amount` decimal(10,2) DEFAULT NULL,
  PRIMARY KEY (`user_expenses_estimates_id`),
  KEY `user_expenses_estimates_category_FK` (`user_expense_category_id`),
  KEY `user_expenses_estimates_users_FK` (`user_id`),
  CONSTRAINT `user_expenses_estimates_category_FK` FOREIGN KEY (`user_expense_category_id`) REFERENCES `user_expense_category` (`user_expense_category_id`),
  CONSTRAINT `user_expenses_estimates_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_preferences` (
  `user_preferences_id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(100) NOT NULL,
  `font_size` varchar(1) DEFAULT NULL,
  `currency_code` varchar(3) DEFAULT NULL,
  `theme` varchar(1) DEFAULT NULL,
  `last_update_tmstp` timestamp NULL DEFAULT NULL,
  `income_month` varchar(1) DEFAULT NULL,
  `show_hide_info` varchar(1) DEFAULT 'S',
  `bank_statement_password` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`user_preferences_id`),
  UNIQUE KEY `user_preferences_unique` (`user_id`),
  CONSTRAINT `user_preferences_users_FK` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

DELIMITER $$

CREATE TRIGGER expense_adjustments_before_insert
BEFORE INSERT
ON expense_adjustments FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER expense_adjustments_before_update
BEFORE UPDATE
ON expense_adjustments FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER expense_category_before_insert
BEFORE INSERT
ON expense_category FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER expense_category_before_update
BEFORE UPDATE
ON expense_category FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER expenses_before_insert
BEFORE INSERT
ON expenses FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER expenses_before_update
BEFORE UPDATE
ON expenses FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER income_before_insert
BEFORE INSERT
ON income FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER income_before_update
BEFORE UPDATE
ON income FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER user_cec_before_insert
BEFORE INSERT
ON user_expense_category FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER limit_user_categories
BEFORE INSERT ON user_expense_category
FOR EACH ROW
BEGIN
  DECLARE cnt INT;
  SELECT COUNT(*) INTO cnt 
  FROM user_expense_category 
  WHERE user_id = NEW.user_id;
  IF cnt >= 20 THEN
    SIGNAL SQLSTATE '45000' 
      SET MESSAGE_TEXT = 'Category limit reached (20)';
  END IF;
END$$

CREATE TRIGGER user_cec_before_update
BEFORE UPDATE
ON user_expense_category FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER user_expenses_before_insert
BEFORE INSERT
ON user_expenses FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

CREATE TRIGGER limit_user_expenses
BEFORE INSERT ON user_expenses
FOR EACH ROW
BEGIN
  DECLARE cnt INT;
  SELECT COUNT(*) INTO cnt 
  FROM user_expenses 
  WHERE user_id = NEW.user_id;
  IF cnt >= 100 THEN
    SIGNAL SQLSTATE '45000' 
      SET MESSAGE_TEXT = 'User expenses limit reached (100)';
  END IF;
END$$

CREATE TRIGGER user_expenses_before_update
BEFORE UPDATE
ON user_expenses FOR EACH ROW
BEGIN
  SET NEW.last_update_tmstp = CURRENT_TIMESTAMP;
END$$

DELIMITER ;

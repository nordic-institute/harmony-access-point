-- This procedure is useful when the database upgrade is done with FOREIGN_KEY_CHECKS set to 0 (for optimization)
-- CALL VALIDATE_ALL_FOREIGN_KEYS() in the schema after the step 3 is finished
-- and after setting FOREIGN_KEY_CHECKS is set to 1
-- The output will be "All FK constraints valid" if the database is healthy and foreign keys are still consistent

-- DELIMITER //

DROP PROCEDURE IF EXISTS VALIDATE_ALL_FOREIGN_KEYS //

CREATE PROCEDURE VALIDATE_ALL_FOREIGN_KEYS()
BEGIN
    DECLARE v_done INT DEFAULT FALSE;
    DECLARE v_table VARCHAR(128);
    DECLARE v_column VARCHAR(128);
    DECLARE v_ref_table VARCHAR(128);
    DECLARE v_ref_column VARCHAR(128);
    DECLARE v_orphans BIGINT;
    DECLARE v_total_orphans BIGINT DEFAULT 0;

    DECLARE fk_cursor CURSOR FOR
        SELECT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
        FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE()
          AND REFERENCED_TABLE_NAME IS NOT NULL;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = TRUE;

    OPEN fk_cursor;

    read_loop: LOOP
        FETCH fk_cursor INTO v_table, v_column, v_ref_table, v_ref_column;
        IF v_done THEN
            LEAVE read_loop;
        END IF;

        SELECT CONCAT('Checking: ', v_table, '.', v_column) AS progress;

        SET @sql = CONCAT(
            'SELECT COUNT(*) INTO @cnt FROM `', v_table, '` c ',
            'LEFT JOIN `', v_ref_table, '` p ON c.`', v_column, '` = p.`', v_ref_column, '` ',
            'WHERE c.`', v_column, '` IS NOT NULL AND p.`', v_ref_column, '` IS NULL'
        );

        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;

        SET v_orphans = @cnt;

        IF v_orphans > 0 THEN
            SELECT CONCAT('FAIL: ', v_table, '.', v_column, ' -> ', v_ref_table, ': ', v_orphans, ' orphans') AS result;
            SET v_total_orphans = v_total_orphans + v_orphans;
        END IF;
    END LOOP;

    CLOSE fk_cursor;

    IF v_total_orphans > 0 THEN
        SELECT CONCAT('VALIDATION FAILED: ', v_total_orphans, ' total orphans') AS result;
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'FK validation failed';
    ELSE
        SELECT 'All FK constraints valid' AS result;
    END IF;
END //

-- DELIMITER ;

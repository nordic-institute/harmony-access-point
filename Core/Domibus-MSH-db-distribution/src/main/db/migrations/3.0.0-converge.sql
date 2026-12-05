--  *********************************************************************
--  Convergence of the migrated path onto the fresh 3.0.0 shape
--  *********************************************************************
--  Four columns whose definition the upgrade chain never reached, so a
--  database migrated from 2.x carried a shape the fresh install does not.
--  Each statement repeats the complete canonical definition read from
--  3.0.0-snapshot.sql, which is what makes it idempotent: applying it to a
--  database that already agrees changes nothing.
--
--  ALGORITHM=INSTANT is explicit because these are metadata-only changes
--  and the engine must not silently choose a copying rebuild on a large
--  production table. No LOCK clause is set, since INSTANT takes none.
--  *********************************************************************

-- TB_EARCHIVE_BATCH.REEXPORTED gains its default and its comment.
ALTER TABLE TB_EARCHIVE_BATCH MODIFY COLUMN REEXPORTED BIT(1) DEFAULT 0 NOT NULL COMMENT 'true if this batch messages were re-exported by a new batch', ALGORITHM=INSTANT;

-- TB_ERROR_LOG.USER_MESSAGE_ID_FK gains the sentinel default of the fresh shape.
ALTER TABLE TB_ERROR_LOG MODIFY COLUMN USER_MESSAGE_ID_FK BIGINT DEFAULT 19700101 NOT NULL, ALGORITHM=INSTANT;

-- TB_USER_MESSAGE_LOG.VERSION gains the optimistic-locking default and comment.
ALTER TABLE TB_USER_MESSAGE_LOG MODIFY COLUMN VERSION INT DEFAULT 0 NOT NULL COMMENT 'Used for optimistic locking mechanism', ALGORITHM=INSTANT;

-- TB_USER_MESSAGE_LOG.SCHEDULED gains its comment, the column itself being already correct.
ALTER TABLE TB_USER_MESSAGE_LOG MODIFY COLUMN SCHEDULED timestamp NULL COMMENT 'the moment when the message was scheduled to be sent', ALGORITHM=INSTANT;

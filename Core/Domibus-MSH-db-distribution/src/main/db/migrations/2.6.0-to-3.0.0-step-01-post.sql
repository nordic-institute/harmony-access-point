--  *********************************************************************
--  Post file of 2.6.0-to-3.0.0-step-01.sql
--  *********************************************************************
--  The imported conversion body is a byte-intact copy of its upstream
--  source, so it recreates FK_MSG_ACK_PROP_MSG_ACK in the upstream shape,
--  without the referential rules the Access Point has carried since 2.0.0.
--  Keeping the Harmony rules out of the imported body is what lets that
--  body stay a faithful copy, and this file re-establishes the rules
--  afterwards.
--
--  The fresh install creates the constraint with these rules
--  (3.0.0-snapshot.sql), and so did every 2.x install (2.0.0-snapshot.sql),
--  so without this file a migrated database would end with a constraint the
--  fresh one does not have.
--
--  The drop is conditional so the file can resume after an interruption
--  between its two operations. A run that dropped the constraint and then
--  failed leaves no constraint to drop, and a plain drop would refuse on
--  the retry. The condition is read from the catalog and applied through a
--  prepared statement, which is the portable way: neither engine accepts a
--  tolerance clause on this drop, and only one of the two documents one at
--  all. The add is unconditional, and re-adding an already hardened
--  constraint is reached only after the drop has removed it.
--  *********************************************************************

SET @fk_present = (
    SELECT COUNT(*)
    FROM information_schema.REFERENTIAL_CONSTRAINTS
    WHERE CONSTRAINT_SCHEMA = DATABASE()
      AND TABLE_NAME = 'TB_MESSAGE_ACKNW_PROP'
      AND CONSTRAINT_NAME = 'FK_MSG_ACK_PROP_MSG_ACK');

SET @drop_when_present = IF(@fk_present > 0,
    'ALTER TABLE TB_MESSAGE_ACKNW_PROP DROP FOREIGN KEY FK_MSG_ACK_PROP_MSG_ACK',
    'DO 0');

PREPARE harmony_drop_msg_ack_prop_fk FROM @drop_when_present;

EXECUTE harmony_drop_msg_ack_prop_fk;

DEALLOCATE PREPARE harmony_drop_msg_ack_prop_fk;

ALTER TABLE TB_MESSAGE_ACKNW_PROP ADD CONSTRAINT FK_MSG_ACK_PROP_MSG_ACK FOREIGN KEY (MESSAGE_ACK_ID_FK) REFERENCES TB_MESSAGE_ACKNW (ID_PK) ON UPDATE CASCADE ON DELETE RESTRICT;

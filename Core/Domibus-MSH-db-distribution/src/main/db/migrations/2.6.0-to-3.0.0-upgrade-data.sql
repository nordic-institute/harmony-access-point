--  *********************************************************************
--  Update Database Script
--  *********************************************************************
--  Change Log: src/main/resources/db/upgrade/5.2/changelog-5.2-data-upgrade.xml
--  *********************************************************************

--  Changeset src/main/resources/db/upgrade/5.2/changelog-5.2-data-upgrade.xml::EDELIVERY-11960_cleanup_deleted_batches::maierga
DELETE FROM TB_EARCHIVE_BATCH WHERE BATCH_STATUS = 'DELETED'
//

--  Changeset src/main/resources/db/upgrade/5.2/changelog-5.2-data-upgrade.xml::EDELIVERY-16220_messages_stuck_in_ready_to_pull::Sebastian-Ion TINCU
UPDATE TB_MESSAGING_LOCK SET INITIATOR=LOWER(INITIATOR) WHERE INITIATOR IS NOT NULL
//

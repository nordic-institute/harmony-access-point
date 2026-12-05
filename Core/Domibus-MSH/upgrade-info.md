```
Release checklist: 
    Replace the Domibus war
    Replace the default plugin(s) property file(s) and jar(s) into "conf/domibus/plugins/config" respectively into "conf/domibus/plugins/lib"
    Replace the dss extension property files and jar into "conf/domibus/extensions/config" respectively into "conf/domibus/extensions/lib"
    Run the appropriate DB upgrade script (eg mysql-5.1.1-to-5.1.2-upgrade.ddl for MySQL or oracle-5.1.1-to-5.1.2-upgrade.ddl for Oracle)
    Upgrade the domibus.properties and logback.xml files present in "conf/domibus" and in case of multitenancy "conf/domibus/domains/domain_name"
    Upgrade the ehcache.xml file present in "conf/domibus/internal"
    Tomcat only: Upgarde the file activemq.xml present in "conf/domibus/internal"
    Wildfly only: Upgrade the file standalone-full.xml present in "domibus/standalone/configuration"
    WebLogic only: Execute the WLST API script import.py (from "/conf/domibus/scripts/upgrades") 5.0-to-5.0.8-WeblogicCluster.properties or 5.0-to-5.0.8-WeblogicSingleServer.properties
                     wlstapi.cmd ../scripts/import.py --property ../5.0-to-5.0.8-WeblogicCluster.properties
    MySQL only:Changed MySQL dialect property from MySQL8Dialect to MySQLDialect in the domibus.properties file:
                            domibus.entityManagerFactory.jpaProperty.hibernate.dialect=org.hibernate.dialect.MySQLDialect
    Oracle only:Changed Oracle dialect property from Oracle10gDialect to OracleDialect in the domibus.properties file:
                            domibus.entityManagerFactory.jpaProperty.hibernate.dialect=org.hibernate.dialect.OracleDialect
    If you have set a custom value for the 'domibus.ui.resend.action.enabled.received.minutes' property, use 'domibus.ui.resend.action.enabled.delay.minutes' property instead.
```

# Domibus upgrade information
Upgrade instructions were translated into AsciiDoc and persisted in the GitLab upgrade repo.
Release page: https://docs.edelivery.tech.ec.europa.eu/domibus-upgrade/#domibus_upgradeguides

Changes to the upgrade info are expected in the /upgrade-doc eDelivery repo via MRs.

### Upgrade repo: 
code.europa.eu/edelivery/upgrade-doc

### Preview in DEV: 
docs.edelivery.tech.ec.europa.eu/domibus-upgrade/dev/main-DEV

Use the same user/pass combo you use for previewing Domibus branches. That's immortalised on the documentation process page:
https://ec.europa.eu/digital-building-blocks/wikis/spaces/EDELINT/pages/699667753/Updating+eDelivery+Tech+Documentation+-+Process+in+place#UpdatingeDeliveryTechDocumentationProcessinplace-PreviewingUpdatedDocumentation-DocsSite

If you hit any permission walls, Dora is your friendly gatekeeper.


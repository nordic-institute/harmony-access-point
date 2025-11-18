#!/bin/sh
JAVA_OPTS="$JAVA_OPTS -Xms4096m -Xmx4096m -Ddomibus.config.location=$CATALINA_BASE/conf/domibus -Dlogback.configurationFile=$CATALINA_BASE\conf\domibus\logback.xml"



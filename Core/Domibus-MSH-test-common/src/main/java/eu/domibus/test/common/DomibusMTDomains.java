package eu.domibus.test.common;

import eu.domibus.api.multitenancy.Domain;

import java.util.ArrayList;
import java.util.List;

public class DomibusMTDomains {

    public static final List<Domain> ALL_DOMAINS = new ArrayList<>();

    public static final String DOMAIN_RED = "red";
    public static final String DOMAIN_DEFAULT = "default";

    static {
        //Domains are defined in the resource folder: src/test/resources/domains (in tomcat project)
        ALL_DOMAINS.add(new Domain(DOMAIN_DEFAULT, "default"));
        ALL_DOMAINS.add(new Domain(DOMAIN_RED,  "red"));
    }

    public static Domain getDomain(String domainCode) {
        for (Domain domain : ALL_DOMAINS) {
            if (domain.getCode().equals(domainCode)) {
                return domain;
            }
        }
        return null;
    }
}

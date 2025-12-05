package eu.domibus.core.message.dictionary;

import eu.domibus.api.model.PartyId;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.Callable;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class PartyIdDictionaryService extends AbstractDictionaryService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PartyIdDictionaryService.class);

    protected PartyIdDao partyIdDao;

    public PartyIdDictionaryService(PartyIdDao partyIdDao) {
        this.partyIdDao = partyIdDao;
    }

    public PartyId findOrCreateParty(String value, String type) {
        if(StringUtils.isBlank(value) || StringUtils.isBlank(type)) {
            LOG.warn("Cannot search party with value [{}] and type [{}]", value, type);
            return null;
        }
        Callable<PartyId> findTask = () -> partyIdDao.findExistingPartyId(value, type);
        Callable<PartyId> findOrCreateTask = () -> partyIdDao.findOrCreateParty(value, type);
        String entityDescription = "PartyId value=[" + value + "] type=[" + type + "]";

        return this.findOrCreateEntity(findTask, findOrCreateTask, entityDescription);
    }

}

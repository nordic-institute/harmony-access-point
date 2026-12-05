package eu.domibus.core.spring;

import eu.domibus.core.plugin.classloader.PluginClassLoader;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(JMockitExtension.class)
class DomibusApplicationInitializerHelperTest {

    @Tested
    DomibusApplicationInitializerHelper helper;

    @Test
    void createPluginClassLoader() {
        String domibusConfigLocation = "/home/domibus";

        File pluginsLocation = new File(domibusConfigLocation + DomibusApplicationInitializerHelper.PLUGINS_LOCATION);
        File extensionsLocation = new File(domibusConfigLocation + DomibusApplicationInitializerHelper.EXTENSIONS_LOCATION);

        PluginClassLoader pluginClassLoader = helper.createPluginClassLoader(domibusConfigLocation);

        assertTrue(pluginClassLoader.getFiles().contains(pluginsLocation));
        assertTrue(pluginClassLoader.getFiles().contains(extensionsLocation));
    }

    @Test
    void createPluginClassLoaderCommaSeparated() {
        String locations = "/usr/local/lib/harmony-ap,/usr/share/harmony-ap";

        PluginClassLoader pluginClassLoader = helper.createPluginClassLoader(locations);

        Collection<File> files = pluginClassLoader.getFiles();
        List<File> fileList = new ArrayList<>(files);

        assertEquals(4, fileList.size());
        assertEquals(new File("/usr/local/lib/harmony-ap/plugins/lib"), fileList.get(0));
        assertEquals(new File("/usr/local/lib/harmony-ap/extensions/lib"), fileList.get(1));
        assertEquals(new File("/usr/share/harmony-ap/plugins/lib"), fileList.get(2));
        assertEquals(new File("/usr/share/harmony-ap/extensions/lib"), fileList.get(3));
    }
}

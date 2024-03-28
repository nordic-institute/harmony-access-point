# IT Tests

## Guidelines

Create an IT test is useful for at least 2 reasons:
- Helps you to develop a new feature or test a bug
- in general you don't need to start a real Domibus instance at the implementation phase
- Helps to detect regressions following a code change or a refactoring

## Abstract class to be used when creating IT tests 

Extend one of the following classes to create an IT test depending on what you need to test:
- Domibus core: AbstractTomcatTestIT
- WS Plugin: AbstractWSPluginTestIT
- FS Plugin: AbstractFSPluginTestIT
- JMS Plugin: AbstractJMSPluginTestIT

## Utility classes used when implementing IT tests

- ITTestsService
- MessageDaoTestUtil

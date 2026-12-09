[![Go to Harmony Community Slack](https://img.shields.io/badge/Go%20to%20Community%20Slack-grey.svg)](https://harmonyedelivery.slack.com/)
[![Get invited](https://img.shields.io/badge/No%20Slack-Get%20invited-green.svg)](https://edelivery.digital/harmony-edelivery-access-community)
[![License badge](https://img.shields.io/badge/license-EUPL-blue.svg)](LICENSE.md)
[![Documentation badge](https://img.shields.io/badge/docs-latest-brightgreen.svg)](https://github.com/nordic-institute/harmony-common/tree/main/doc)
[![Support badge]( https://img.shields.io/badge/support-sof-yellowgreen.svg)](https://edelivery.digital/contact)

# Harmony eDelivery Access - Access Point

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/harmony-ap-logo-dark.png">
  <img alt="Harmony eDelivery Access - Access Point logo" src=".github/assets/harmony-ap-logo.png">
</picture>

## About the Repository

This repository contains the source code of the AS4 Access Point component of Harmony eDelivery Access. 

Harmony eDelivery Access by [NIIS](https://niis.org) is a free and actively maintained open-source component for joining one or more eDelivery policy domains.

Harmony Access Point is based on upon the [Domibus](https://ec.europa.eu/digital-building-blocks//code/projects/EDELIVERY/repos/domibus/) open source project by the [European Commission](https://ec.europa.eu/). 

Harmony Access Point operators can register their Harmony instance with NIIS. More information about Harmony Product Registration is available on the [Harmony website](https://edelivery.digital/product-registration).

## Documentation

The official Harmony documentation is available in a separate repository that can be found [here](https://github.com/nordic-institute/harmony-common/).

In addition, the following documents that are available on the [Domibus release page](https://ec.europa.eu/digital-building-blocks/sites/display/DIGITAL/Domibus) are applicable for the Harmony Access Point too:

 * Administration Guide 
 * Testing guide
 * Interface Control Documents of the default plugins
 * Plugin cookbook 
 * Software Architecture Document.

## Build

In order to build Harmony Access Point including all release artifacts use the following profiles:

    mvn clean install -Ptomcat -Pdefault-plugins -Pdatabase -PUI 

**Note:** Running the tests takes a long time (~20 min or more).

Integration tests can be skipped using the `skipITs` property:

    mvn clean install -Ptomcat -Pdefault-plugins -Pdatabase -PUI -DskipITs=true

All tests can be skipped using the `maven.test.skip` property

    mvn clean install -Ptomcat -Pdefault-plugins -Pdatabase -PUI -Dmaven.test.skip=true

Full build instruction are available in the `harmony-common` [repository](https://github.com/nordic-institute/harmony-common/).

## Install and Run

Instructions to install and run Harmony Access Point are available in the `harmony-common` [repository](https://github.com/nordic-institute/harmony-common/).

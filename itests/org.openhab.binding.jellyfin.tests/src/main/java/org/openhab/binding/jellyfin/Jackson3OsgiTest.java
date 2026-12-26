/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.jellyfin;

import static org.junit.jupiter.api.Assertions.*;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.openhab.binding.jellyfin.internal.api.ApiClientWrapper;
import org.openhab.binding.jellyfin.internal.gen.current.model.UserDto;
import org.openhab.core.test.java.JavaOSGiTest;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleWire;
import org.osgi.framework.wiring.BundleWiring;

import tools.jackson.databind.ObjectMapper;

/**
 * Verifies Jackson 3 package wiring and Jellyfin JSON mapping in OSGi.
 *
 * @author Patrik Gfeller - Initial contribution
 */
@NonNullByDefault
public class Jackson3OsgiTest extends JavaOSGiTest {

    @Test
    public void testJackson3IsProvidedByAnotherBundleAndDeserializesJellyfinData() throws Exception {
        Bundle bindingBundle = Objects.requireNonNull(FrameworkUtil.getBundle(ApiClientWrapper.class));
        Bundle jacksonBundle = Objects.requireNonNull(FrameworkUtil.getBundle(ObjectMapper.class));
        BundleWiring bindingWiring = Objects.requireNonNull(bindingBundle.adapt(BundleWiring.class));

        BundleWire databindWire = bindingWiring.getRequiredWires(PackageNamespace.PACKAGE_NAMESPACE).stream()
                .filter(wire -> "tools.jackson.databind"
                        .equals(wire.getCapability().getAttributes().get(PackageNamespace.PACKAGE_NAMESPACE)))
                .findFirst().orElseThrow();

        assertNotEquals(bindingBundle, jacksonBundle);
        assertEquals(jacksonBundle, databindWire.getProviderWiring().getBundle());

        String json = """
                {
                    "Name": "openhab",
                    "Id": "cc89f0df805247a5aab1fe3d27b19183",
                    "LastLoginDate": "2024-11-06T00:51:53.1062829Z"
                }
                """;
        ObjectMapper mapper = new ApiClientWrapper().getObjectMapper();
        UserDto user = Objects.requireNonNull(mapper.readValue(json, UserDto.class));

        assertEquals(UUID.fromString("cc89f0df-8052-47a5-aab1-fe3d27b19183"), user.getId());
        assertEquals(OffsetDateTime.parse("2024-11-06T00:51:53.1062829Z"), user.getLastLoginDate());
    }
}

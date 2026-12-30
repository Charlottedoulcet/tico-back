package com.femcoders.tico.dto;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class ResponseDtoDatesTest {

    private static final String PACKAGE_PATH = "com/femcoders/tico/dto/response";
    private static final Set<Class<?>> FORBIDDEN = Set.of(
            LocalDateTime.class, LocalDate.class, LocalTime.class, Date.class, java.sql.Timestamp.class);

    @Test
    void should_not_expose_dates_without_offset_in_any_response_dto() throws Exception {
        List<Class<?>> classes = responseClasses();
        assertFalse(classes.isEmpty(), "No response DTO found");

        List<String> offenders = new ArrayList<>();
        Set<Class<?>> visited = new HashSet<>();
        for (Class<?> c : classes) {
            scan(c, visited, offenders);
        }
        assertTrue(offenders.isEmpty(), "Dates without offset in response DTOs: " + offenders);
    }

    private List<Class<?>> responseClasses() throws IOException, ClassNotFoundException {
        List<Class<?>> result = new ArrayList<>();
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:" + PACKAGE_PATH + "/**/*.class");
        for (Resource r : resources) {
            String url = r.getURL().toString();
            String name = url.substring(url.indexOf(PACKAGE_PATH)).replace(".class", "").replace('/', '.');
            result.add(Class.forName(name));
        }
        return result;
    }

    private void scan(Class<?> type, Set<Class<?>> visited, List<String> offenders) {
        if (!visited.add(type)) {
            return;
        }
        for (Field f : type.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            check(type.getSimpleName() + "." + f.getName(), f.getGenericType(), visited, offenders);
        }
    }

    private void check(String where, Type t, Set<Class<?>> visited, List<String> offenders) {
        if (t instanceof Class<?> c) {
            if (FORBIDDEN.contains(c)) {
                offenders.add(where + " : " + c.getSimpleName());
            } else if (c.isArray()) {
                check(where, c.getComponentType(), visited, offenders);
            } else if (c.getName().startsWith("com.femcoders.tico.")) {
                scan(c, visited, offenders);
            }
        } else if (t instanceof ParameterizedType p) {
            check(where, p.getRawType(), visited, offenders);
            for (Type a : p.getActualTypeArguments()) {
                check(where, a, visited, offenders);
            }
        } else if (t instanceof GenericArrayType g) {
            check(where, g.getGenericComponentType(), visited, offenders);
        } else if (t instanceof WildcardType w) {
            for (Type b : w.getUpperBounds()) {
                check(where, b, visited, offenders);
            }
        }
    }
}

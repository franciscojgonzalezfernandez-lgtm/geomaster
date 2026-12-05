package com.geomaster.core.api;

import io.swagger.v3.oas.annotations.media.Schema;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * springdoc keys component schemas by simple name, so two records with one name silently merge in the
 * contract (dashboard T9/T10, recommendations design). Every record reachable from a controller must
 * have its own schema name.
 */
class SchemaNameUniquenessTest {

    @Test
    void everyApiRecordHasAUniqueSchemaName() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Set<Class<?>> seen = new HashSet<>();
        for (BeanDefinition d : scanner.findCandidateComponents("com.geomaster.core")) {
            for (Method m : Class.forName(d.getBeanClassName()).getDeclaredMethods()) {
                walk(m.getGenericReturnType(), seen);
                for (Parameter p : m.getParameters()) {
                    if (p.isAnnotationPresent(RequestBody.class)) {
                        walk(p.getParameterizedType(), seen);
                    }
                }
            }
        }
        Map<String, List<String>> byName = new TreeMap<>();
        for (Class<?> c : seen) {
            Schema s = c.getAnnotation(Schema.class);
            String name = s != null && !s.name().isEmpty() ? s.name() : c.getSimpleName();
            byName.computeIfAbsent(name, k -> new ArrayList<>()).add(c.getName());
        }
        Map<String, List<String>> clashes = new TreeMap<>();
        byName.forEach((n, cs) -> {
            if (cs.size() > 1) {
                clashes.put(n, cs);
            }
        });
        assertEquals(Map.of(), clashes);
    }

    private static void walk(Type t, Set<Class<?>> seen) {
        if (t instanceof ParameterizedType p) {
            walk(p.getRawType(), seen);
            for (Type a : p.getActualTypeArguments()) {
                walk(a, seen);
            }
        } else if (t instanceof Class<?> c && (c.isRecord() || c.isEnum()) && c.getName().startsWith("com.geomaster")
                && seen.add(c) && c.isRecord()) {
            for (RecordComponent rc : c.getRecordComponents()) {
                walk(rc.getGenericType(), seen);
            }
        }
    }
}

package com.blvalidator;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Reglas de arquitectura verificadas en cada build. Dos paquetes en ciclo no se pueden entender,
 * probar ni extraer por separado: en la práctica funcionan como uno solo.
 */
@AnalyzeClasses(packages = "com.blvalidator", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    // Cada subpaquete directo de com.blvalidator (template, carrier, auth…) es una "rebanada".
    @ArchTest
    static final ArchRule packagesAreFreeOfCycles =
            slices().matching("com.blvalidator.(*)..").should().beFreeOfCycles();
}

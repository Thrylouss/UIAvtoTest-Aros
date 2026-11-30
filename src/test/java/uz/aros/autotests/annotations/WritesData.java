package uz.aros.autotests.annotations;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Тест СОЗДАЁТ или МЕНЯЕТ записи на общем staging (справочники, акции, документы, роли…) и убирает их за собой.
 *
 * <p>Правила для таких тестов (см. README, раздел «Тесты админки, которые меняют данные»):
 * всё созданное называется с префиксом {@code AUTOTEST} и удаляется/отменяется в конце теста — даже если тест упал
 * (уборка регистрируется методом {@code cleanup(...)} в {@code AdminUiTest}); деньги, долги и остатки меняются
 * только у тестового аккаунта или на тестовых складах {@code QA-Warehouse-A/B}.
 *
 * <p>Тег позволяет запускать админку «только чтение»: {@code mvn test -Dgroups='admin & !writes-data & !creates-order'}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Tag("writes-data")
public @interface WritesData {
}

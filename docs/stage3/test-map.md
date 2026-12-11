# Deterministic tests: test-to-class map

No test calls a real model: tests that need an LLM use the mock or a scripted fake client, and every run gives the same result.
Run all: `mvn test` (333 test executions in 45 test classes, 0 failures; 330 at commit `0f52442`, before the limits-bot fix added 3). The coverage figures below were measured at `0f52442`.
Coverage: `mvn org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.12:report`, then open `target/site/jacoco/index.html`.

| Package | Test classes (test methods) | Line coverage |
|---|---|---|
| agent | AgentPartsTest (9), CfoAgentTest (17), FinanceToolsTest (16), MonthlyReviewTest (3), ToolRegistryTracingTest (4), TransactionQueryParserTest (5) | 96.6% |
| agent.llm | ClaudeClientAdapterTest (8) | 89.6% |
| agent.tools | covered through FinanceToolsTest and CfoAgentTest | 97.0% |
| app | AppConfigTest (3), DemoDatasetTest (5) | 89.2% |
| automation | AutomationTest (13) | 89.1% |
| automation.limits | LimitsRefreshTest (8), LimitsServiceTest (4) | 74.3% |
| categorization | CategorizationServiceTest (7), DefaultRulesTest (1), LlmCategorizerTest (4) | 96.3% |
| command | CommandHistoryTest (5) | 94.2% |
| domain | DomainRulesTest (6), MoneyTest (8), NetWorthCompositeTest (5), TransactionTest (5) | 91.5% |
| eval | EvalSessionTest (12) | 81.8% |
| events | EventBusTest (4) | 96.5% |
| importer | AiFormatReaderTest (6), CsvTransactionAdapterTest (8) | 91.1% |
| persistence.memory | covered indirectly by service and agent tests | 62.3% |
| persistence.sqlite | MigrationTest (1), SqliteRepositoriesTest (6) | 93.3% |
| planning | AffordabilityTest (7), BudgetServiceTest (6), DebtPayoffPlannerTest (9), ExtraMoneyPlannerTest (5), FireCalculatorTest (11), FireFromMyDataTest (2), NetWorthAndGoalsTest (14), PlanningExtrasTest (6), RecurringChargeDetectorTest (14), RegisteredAccountServiceTest (13), RrspInterestTest (1), SavingsAndRoomTest (13) | 96.0% |
| reports | MonthlyReportTest (5) | 97.6% |
| services | TransactionFilterTest (4), TransactionServiceTest (7) | 99.1% |
| telemetry | covered by ToolRegistryTracingTest and ClaudeClientAdapterTest | 100.0% |
| ui.cli | InputCommandsTest (8), MapleCfoCliTest (9), MoreCliCommandsTest (10), TaskModeTest (6) | 78.8% |
| ui.gui | none: JavaFX GUI, tested by hand (Stage 2 Video A) | 0.0% |

Total line coverage: 62.3%, or 89.8% without the JavaFX GUI package (`ui.gui`).

Stage 3 added: `EvalSessionTest` (evaluation protocol, fresh data per Case, confirm/dismiss, no silent mock), `DefaultRulesTest` (the 8 merchant rules),
`RrspInterestTest` (interest is not earned income), `ToolRegistryTracingTest` and new `ClaudeClientAdapterTest` cases (trace spans),
and new `CfoAgentTest`/`AgentPartsTest` cases for the memory fix (tool results kept, pending ids in the prompt, replacing proposals).
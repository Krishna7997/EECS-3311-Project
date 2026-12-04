# Deterministic tests: test-to-class map

No test calls a real model: LLM-dependent tests use the mock client, so every run gives the same result.
Run all: `mvn test` (294 tests, 41 classes). Coverage: `mvn verify`, then open `target/site/jacoco/index.html`.

| Package | Test class (tests) | Line coverage |
|---|---|---|
| agent | AgentPartsTest (7), CfoAgentTest (11), FinanceToolsTest (16), MonthlyReviewTest (3), TransactionQueryParserTest (5) | 95.9% |
| agent.llm | ClaudeClientAdapterTest (5) | 85.2% |
| agent.tools | covered through FinanceToolsTest and CfoAgentTest | 97.0% |
| app | AppConfigTest (3), DemoDatasetTest (5) | 88.3% |
| automation | AutomationTest (13) | 90.2% |
| automation.limits | LimitsRefreshTest (8), LimitsServiceTest (4) | 74.3% |
| categorization | CategorizationServiceTest (7), LlmCategorizerTest (4) | 96.3% |
| command | CommandHistoryTest (5) | 95.1% |
| domain | DomainRulesTest (6), MoneyTest (8), NetWorthCompositeTest (5), TransactionTest (5) | 91.5% |
| events | EventBusTest (4) | 96.5% |
| importer | AiFormatReaderTest (6), CsvTransactionAdapterTest (8) | 91.1% |
| persistence.memory | covered indirectly by service and agent tests | 62.3% |
| persistence.sqlite | MigrationTest (1), SqliteRepositoriesTest (6) | 93.3% |
| planning | AffordabilityTest (7), BudgetServiceTest (6), DebtPayoffPlannerTest (9), ExtraMoneyPlannerTest (5), FireCalculatorTest (11), FireFromMyDataTest (2), NetWorthAndGoalsTest (14), PlanningExtrasTest (6), RecurringChargeDetectorTest (14), RegisteredAccountServiceTest (13), SavingsAndRoomTest (13) | 96.0% |
| reports | MonthlyReportTest (5) | 97.6% |
| services | TransactionFilterTest (4), TransactionServiceTest (7) | 99.1% |
| ui.cli | InputCommandsTest (8), MapleCfoCliTest (9), MoreCliCommandsTest (10), TaskModeTest (6) | 79.1% |
| ui.gui | none: JavaFX GUI, tested by hand (Video A) | 0.0% |

Total line coverage: 60.9% (89.7% without the JavaFX GUI package).

Gaps worth a few tests before the report: persistence.memory (62%), automation.limits (74%), ui.cli (79%), and the new `--eval-session` entry point once Codex adds it.
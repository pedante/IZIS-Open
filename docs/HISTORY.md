# Research and verification archive

[简体中文索引](zh-CN/README.md#研究与验收) · [Current acceptance](RELEASE.md)

Earlier versions used the name **Smart Go**. These reports describe their own builds, including failures and work that was still open at the time. For present behavior use the player, developer and protocol guides.

| Period | What to look up |
| --- | --- |
| Early hardware integration | [First public hardware guide at 0.3.2](https://github.com/pedante/IZIS-Open/blob/31ad837/hardware/README.md) · [0.5 physical checklist](../smart-go/PHYSICAL-ACCEPTANCE-0.5.md). |
| 0.6 | [Implementation and validation](../smart-go/VALIDATION-0.6.md) · [Physical acceptance procedure](../smart-go/PHYSICAL-ACCEPTANCE-0.6.md). |
| Early 1.0 readiness review, based on the 0.6 working tree | [Decision and baseline](../smart-go/audit/v1-readiness/01_EXECUTIVE_REVIEW.md) · [App journeys](../smart-go/audit/v1-readiness/02_UX_UI_AUDIT.md) · [Data lifecycle](../smart-go/audit/v1-readiness/03_CODE_AND_DATA_AUDIT.md) · [Hardware and providers](../smart-go/audit/v1-readiness/04_AI_HARDWARE_INTEGRATIONS.md) · [Test coverage](../smart-go/audit/v1-readiness/05_TEST_COVERAGE_AND_PERFORMANCE.md). |
| 0.7–0.7.1 | [Corrections](../smart-go/audit/v0.7-corrections/IMPLEMENTATION.md) · [Technical follow-up](../smart-go/audit/v0.7-followup/TECHNICAL_FOLLOWUP.md) · [SGF and archive verification](../smart-go/audit/v0.7.1/VERIFICATION.md). |
| 0.8 | [Design and navigation](../smart-go/audit/v0.8.0/DESIGN.md) · [Validation](../smart-go/audit/v0.8.0/VALIDATION.md) · [Visual comparisons](../smart-go/audit/v0.8.0/VISUAL_COMPARISONS.md) · [Library timing diagnosis](../smart-go/audit/v0.8.0/library-performance/DIAGNOSIS.md). |
| 0.9 and 0.9.2 | [0.9 release and timings](../smart-go/audit/v0.9.0/RELEASE.md) · [0.9 physical checklist](../smart-go/audit/v0.9.0/PHYSICAL-ACCEPTANCE.md) · [0.9.2 RC evidence](../smart-go/V0.9_STATUS.md) · [Three Library layouts and physical performance](../smart-go/screens/library/README.md). |
| Board-only decision and branding | [Archived ordinary Android assessment](../smart-go/ANDROID-EDITION.md), including the older match-speed regression evidence. The proposed Android Edition is not part of this release. |

## Hardware research

The public record starts with the [manufacturer SDK at the audited revision](https://github.com/yzkj2213/CodeLibSerialPort/tree/e53f21a20d90e2bdc925d3b3c72300971230191e), [older USB demonstration](https://github.com/xieren58/ProtocolDemo), and [community protocol guide](https://github.com/wjchen-vlsi/izis_go_board_reng/blob/main/izis_protocol_spec.md). Maintainer-only preservation notes used for this revision include `IZIS_SYSTEM_REPORT.md`, `IZIS_V02_PROTOCOL_AND_TEST_RESULTS.md`, `IZIS_LED_IMPLEMENTATION_COMPARISON.md`, and the early v0.2.5 and v0.3 LED reports. These document inspected paths and experiments. Their backed-up APKs and disassembly are not public distribution assets. [Current hardware findings](../hardware/README.md)

The historical lighting comparison recommended keeping a full grid and using the app's own dim software frame. The old proposal was conditional on targeted-off behavior. The current controller has additional cleanup and recovery paths, including a full clear for some review changes. Do not copy old teardown sequences onto current hardware.

## Open research questions

- Was the poll cadence chosen from a measured sensor or Android-service limit, or tuned by feel? The current code documents its schedule and stability windows. A contemporaneous choice of 1,000 ms was not identified.
- Which M339 MCU revisions reliably support off for each combination of SHP, HOTA and software frames? The manufacturer description, software model and individual device observations do not cover every transition.
- Which launcher versions leave compact mode behind after stock play, and did recovery to BOD19 need any device-specific timing? The current study path checks a full snapshot before resuming.
- No current or temperature measurements establish a maximum number of LEDs or a calibrated relation between preset RGB and actual brightness. The old stock count-based brightness rule is not a hardware limit.
- The older reports compared selected Fox and Original Go paths. Exact execution of every Unity screen and retention of every stock configuration across exit were not established.

[What still needs to be photographed or demonstrated](presentation/MEDIA.md)

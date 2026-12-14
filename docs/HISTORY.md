# Release history and hardware research

[Current checks](RELEASE.md) · [简体中文](zh-CN/README.md#研究与验收) · [Current downloads](https://github.com/pedante/IZIS-Open/releases)

| Version | Milestone |
| --- | --- |
| [1.0 RC4](https://github.com/pedante/IZIS-Open/releases/tag/v1.0.0-rc.4) | First production-signed test build. [One-time migration](../smart-go/desktop/QUICKSTART.md#one-time-migration) for older installations. |
| [1.0 RC3](https://github.com/pedante/IZIS-Open/tree/v1.0.0-rc.3) | Updated Windows and Linux installers, bilingual setup and optional provider transfer. |
| [RC2](https://github.com/pedante/IZIS-Open/tree/v1.0.0-rc.2) · [RC1](https://github.com/pedante/IZIS-Open/tree/v1.0.0-rc.1) | Source tags for eight-digit comparison and guided installation. RC3 corrected the Windows launcher. |
| [0.9.2 RC2](https://github.com/pedante/IZIS-Open/tree/v0.9.2-rc.2) · [RC1](https://github.com/pedante/IZIS-Open/tree/v0.9.2-rc.1) | Earlier Smart Go source tags. [Historical reports by version](https://github.com/pedante/IZIS-Open/blob/88f5601/docs/HISTORY.md). |

## Hardware research

The public record starts with the [manufacturer SDK at the audited revision](https://github.com/yzkj2213/CodeLibSerialPort/tree/e53f21a20d90e2bdc925d3b3c72300971230191e), [older USB demonstration](https://github.com/xieren58/ProtocolDemo), and [community protocol guide](https://github.com/wjchen-vlsi/izis_go_board_reng/blob/main/izis_protocol_spec.md). Maintainer-only preservation notes used for this revision include `IZIS_SYSTEM_REPORT.md`, `IZIS_V02_PROTOCOL_AND_TEST_RESULTS.md`, `IZIS_LED_IMPLEMENTATION_COMPARISON.md`, and the early v0.2.5 and v0.3 LED reports. These document inspected paths and experiments. Their backed-up APKs and disassembly are not public distribution assets. [Current hardware findings](../hardware/README.md)

The historical lighting comparison recommended keeping a full grid and using the app's own dim software frame. The old proposal was conditional on targeted-off behavior. The current controller has additional cleanup and recovery paths, including a full clear for some review changes. Do not copy old teardown sequences onto current hardware.

## Open research questions

- Was the poll cadence chosen from a measured sensor or Android-service limit, or tuned by feel? The current code documents its schedule and stability windows. A contemporaneous choice of 1,000 ms was not identified.
- Which M339 MCU revisions reliably support off for each combination of SHP, HOTA and software frames? The manufacturer description, software model and individual device observations do not cover every transition.
- Which launcher versions leave compact mode behind after stock play, and did recovery to BOD19 need any device-specific timing? The current study path checks a full snapshot before resuming.
- No current or temperature measurements establish a maximum number of LEDs or a calibrated relation between preset RGB and actual brightness. The old stock count-based brightness rule is not a hardware limit.
- The older reports compared selected Fox and Original Go paths. Exact execution of every Unity screen and retention of every stock configuration across exit were not established.

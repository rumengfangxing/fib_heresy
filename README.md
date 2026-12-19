# FIB: Heresy (`fib_heresy`) — 《菌染亵渎：异端》

Minecraft `1.20.1` · Forge `47.4.16+` · **Fungal Infection: Spore (`spore`) 附属模组**

## 首批实装内容：末影人异变进化线
- **掠影者 (`fib_heresy:shadow_stalker`)** — 继承 `EvolvedInfected`（进化体）
  - 保留末影人特性（遇水受伤、受击/追击瞬移）并融合 Spore 菌染特性
  - 水中或雨中受伤瞬移走时，在原地释放 **Spore 毒气云**（附带 `Seffects.CORROSION` + `Seffects.MYCELIUM` 与孢子粒子）
- **寄影者 (`fib_heresy:shadow_host`)** — 继承 `Hyper`（超进化体）
  - 继承掠影者的全部特性与水中毒气瞬移机制
  - **闪避机制**：每分钟获得 **3 次**闪避充能（每 **5 秒**最多触发 1 次）；受击时触发 **0.5 秒（10 ticks）**伤害与击退免疫，并在客户端呈现 **3 道重叠扭曲残影模糊动效**（`Embeddium` 安全，零额外实体）
  - **无 UI 读数**：肩背悬浮的 3 枚发光影核直接对应当前剩余闪避次数

## 本地构建依赖说明
- `build.gradle` 支持直接读取 `libs/` 下的 `spore_1.20.1_2.2.0j.jar`（已通过 `.gitignore` 忽略大文件）；运行本地 `./gradlew.bat build` 前，请将整合包 `mods/spore_1.20.1_2.2.0j.jar` 复制到本仓库 `libs/` 目录。
- 动画依赖 `GeckoLib 4` (`4.8.5`) 通过 Cloudsmith Maven 自动解析。

## 后续路线
- 细化 Blockbench `.bbmodel` 骨骼与 Spore 原生贴图 UV 拼接
- 接入更多菌染/军工/巫术主题精英怪与旗舰多阶段 Boss

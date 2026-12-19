package io.github.tki_sor.veilmatics.bootstrap;
import io.github.tki_sor.veilmatics.server.ClayWorks;
import io.github.tki_sor.veilmatics.server.BucketPlant;
import io.github.tki_sor.veilmatics.server.BucketFlight;
import io.github.tki_sor.veilmatics.server.PaperMill;

import io.github.tki_sor.veilmatics.server.LunarTemperBlock;
import io.github.tki_sor.veilmatics.server.RotaryParts;
import io.github.tki_sor.veilmatics.server.ReheatParts;
import io.github.tki_sor.veilmatics.server.QuenchParts;
import io.github.tki_sor.veilmatics.server.ForgeParts;
import io.github.tki_sor.veilmatics.server.PlateRollBlock;
import io.github.tki_sor.veilmatics.server.PressureVessel;
import io.github.tki_sor.veilmatics.server.ResonantEtchBlock;
import io.github.tki_sor.veilmatics.server.ResonantEtchWork;
import io.github.tki_sor.veilmatics.server.EtchingGallery;
import io.github.tki_sor.veilmatics.server.EtchingPart;
import io.github.tki_sor.veilmatics.server.EtchDiverter;
import io.github.tki_sor.veilmatics.server.EtchBoardSpool;
import io.github.tki_sor.veilmatics.server.LunarGridTapBlock;
import io.github.tki_sor.veilmatics.server.LunarSpring;
import io.github.tki_sor.veilmatics.server.LunarHeatReceiverBlock;
import io.github.tki_sor.veilmatics.server.LunarTemperWork;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.tki_sor.veilmatics.server.PitWorks;
import io.github.tki_sor.veilmatics.server.PitCapstan;
import io.github.tki_sor.veilmatics.server.PitBackhaul;
import io.github.tki_sor.veilmatics.server.SeismicArray;
import io.github.tki_sor.veilmatics.server.GangueScreen;
import io.github.tki_sor.veilmatics.server.GeothermalWell;
import io.github.tki_sor.veilmatics.server.FiringTower;
import io.github.tki_sor.veilmatics.server.DressingBridge;
import io.github.tki_sor.veilmatics.server.SawTrolley;
import io.github.tki_sor.veilmatics.server.DressingMill;
import io.github.tki_sor.veilmatics.server.DressingTable;
import io.github.tki_sor.veilmatics.server.DressingDrive;
import io.github.tki_sor.veilmatics.server.YardReclaimGallery;
import io.github.tki_sor.veilmatics.server.YardCascade;
import io.github.tki_sor.veilmatics.server.YardStackway;
import io.github.tki_sor.veilmatics.server.Stockyard;
import io.github.tki_sor.veilmatics.server.WireQuarry;
import io.github.tki_sor.veilmatics.server.QuarryCoolant;
import io.github.tki_sor.veilmatics.server.QuarrySpreader;
import io.github.tki_sor.veilmatics.server.QuarryGradePost;
import io.github.tki_sor.veilmatics.server.QuarryPaving;
import io.github.tki_sor.veilmatics.server.QuarryScraper;
import io.github.tki_sor.veilmatics.server.QuarryLedger;
import io.github.tki_sor.veilmatics.server.QuarrySheave;
import io.github.tki_sor.veilmatics.server.KilnRecuperator;
import io.github.tki_sor.veilmatics.server.KilnDryingRack;
import io.github.tki_sor.veilmatics.server.MineDrifts;
import io.github.tki_sor.veilmatics.server.InductionHearth;
import io.github.tki_sor.veilmatics.server.GravityWash;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.TraverseWayBlock;
import io.github.tki_sor.veilmatics.server.TwinRunwayBlock;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock;
import io.github.tki_sor.veilmatics.server.BlueprintBenchBlock;
import io.github.tki_sor.veilmatics.server.BlueprintEntity;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.FlywheelStarterBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.EqualizingValveBlock;
import io.github.tki_sor.veilmatics.server.MakeupValveBlock;
import io.github.tki_sor.veilmatics.server.GeologicSamplerItem;
import io.github.tki_sor.veilmatics.server.HeatBridgeBlock;
import io.github.tki_sor.veilmatics.server.RecuperatorBlock;
import io.github.tki_sor.veilmatics.server.LotGateBlock;
import io.github.tki_sor.veilmatics.server.PairingDrumBlock;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.server.CapacitorTapBlock;
import io.github.tki_sor.veilmatics.server.SurplusCoilBlock;
import io.github.tki_sor.veilmatics.server.FuelBalancerBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagEntity;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock;
import io.github.tki_sor.veilmatics.server.CallBoardBlock;
import io.github.tki_sor.veilmatics.server.CallBoardEntity;
import io.github.tki_sor.veilmatics.server.GapWatchBlock;
import io.github.tki_sor.veilmatics.server.GapWatchEntity;
import io.github.tki_sor.veilmatics.server.TapeSplicerBlock;
import io.github.tki_sor.veilmatics.server.TapeSplicerEntity;
import io.github.tki_sor.veilmatics.server.RatioBalanceBlock;
import io.github.tki_sor.veilmatics.server.RatioBalanceEntity;
import io.github.tki_sor.veilmatics.server.ShiftClockBlock;
import io.github.tki_sor.veilmatics.server.FlowChartItem;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import io.github.tki_sor.veilmatics.server.ShiftCardItem;
import io.github.tki_sor.veilmatics.server.DemandSlipItem;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.server.ShiftClockEntity;
import io.github.tki_sor.veilmatics.server.IndicatorRodBlock;
import io.github.tki_sor.veilmatics.server.FlapBoardBlock;
import io.github.tki_sor.veilmatics.server.FlapBoardEntity;
import io.github.tki_sor.veilmatics.server.WitnessRelayBlock;
import io.github.tki_sor.veilmatics.server.WitnessRelayEntity;
import io.github.tki_sor.veilmatics.server.DeviationRelayBlock;
import io.github.tki_sor.veilmatics.server.DeviationRelayEntity;
import io.github.tki_sor.veilmatics.server.FlowVaneBlock;
import io.github.tki_sor.veilmatics.server.FlowVane;
import io.github.tki_sor.veilmatics.server.FlowPlotterBlock;
import io.github.tki_sor.veilmatics.server.FlowPlotter;
import io.github.tki_sor.veilmatics.server.SplitYokeBlock;
import io.github.tki_sor.veilmatics.server.SplitYoke;
import io.github.tki_sor.veilmatics.server.TapeDeckBlock;
import io.github.tki_sor.veilmatics.server.TapeDeckEntity;
import io.github.tki_sor.veilmatics.server.ChartRecorderBlock;
import io.github.tki_sor.veilmatics.server.ChartRecorderEntity;
import io.github.tki_sor.veilmatics.server.TraceRollItem;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import io.github.tki_sor.veilmatics.server.CamDrumBlock;
import io.github.tki_sor.veilmatics.server.CamDrumEntity;
import io.github.tki_sor.veilmatics.server.PunchedStripItem;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import io.github.tki_sor.veilmatics.server.TallyCounterBlock;
import io.github.tki_sor.veilmatics.server.TallyCounterEntity;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.PowerDisconnectBlock;
import io.github.tki_sor.veilmatics.server.FeederGovernorBlock;
import io.github.tki_sor.veilmatics.server.WireBridgeBlock;
import io.github.tki_sor.veilmatics.server.ThermalBreakerBlock;
import io.github.tki_sor.veilmatics.server.SupplyYokeBlock;
import io.github.tki_sor.veilmatics.server.MastHead;
import io.github.tki_sor.veilmatics.server.GravityWinchBlock;
import io.github.tki_sor.veilmatics.server.SunwellBlock;
import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock;
import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.server.ReturnCasingBlock;
import io.github.tki_sor.veilmatics.server.DraftStackBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.TraverseWayBlock;
import io.github.tki_sor.veilmatics.server.TwinRunwayBlock;
import io.github.tki_sor.veilmatics.server.SteamEngineBlock;
import io.github.tki_sor.veilmatics.server.SteamDrumBlock;
import io.github.tki_sor.veilmatics.server.ThermopileBlock;
import io.github.tki_sor.veilmatics.server.DuskGlassBlock;
import io.github.tki_sor.veilmatics.server.SandReservoir;
import io.github.tki_sor.veilmatics.server.DemandDial;
import io.github.tki_sor.veilmatics.server.DemandWatchBlock;
import io.github.tki_sor.veilmatics.server.SunRiserBlock;
import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.WeightFrameBlock;
import io.github.tki_sor.veilmatics.server.Counterweight;
import io.github.tki_sor.veilmatics.server.SpanMastBlock;
import io.github.tki_sor.veilmatics.server.WindingBlock;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.LodeGaugeBlock;
import io.github.tki_sor.veilmatics.server.HoistFrameBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.CrystalPanBlock;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock;
import io.github.tki_sor.veilmatics.server.CrusherRollBlock;
import io.github.tki_sor.veilmatics.server.ContinuousCasterBlock;
import io.github.tki_sor.veilmatics.server.ChillRollBlock;
import io.github.tki_sor.veilmatics.server.CastingTroughBlock;
import io.github.tki_sor.veilmatics.server.CastingDiverterBlock;
import io.github.tki_sor.veilmatics.server.CarbonHeadBlock;
import io.github.tki_sor.veilmatics.server.GearLatheBlock;
import io.github.tki_sor.veilmatics.server.PrecisionWorksBlock;
import io.github.tki_sor.veilmatics.server.MachiningDriveBlock;
import io.github.tki_sor.veilmatics.server.MachiningPortBlock;
import io.github.tki_sor.veilmatics.server.PortalLandingBlock;
import io.github.tki_sor.veilmatics.server.PortalLandingEntity;
import io.github.tki_sor.veilmatics.server.PrecisionFixtureBlock;
import io.github.tki_sor.veilmatics.server.PalletChanger;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock;
import io.github.tki_sor.veilmatics.server.IndexingHeadBlock;
import io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock;
import io.github.tki_sor.veilmatics.server.TimberMillBlock;
import io.github.tki_sor.veilmatics.server.PulpScreenBlock;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.server.RecoverySluiceBlock;
import io.github.tki_sor.veilmatics.server.CharcoalKilnBlock;
import io.github.tki_sor.veilmatics.server.KilnChamberBlock;
import io.github.tki_sor.veilmatics.server.BlastFoundryBlock;
import io.github.tki_sor.veilmatics.server.BlastSectionBlock;
import io.github.tki_sor.veilmatics.server.BlastStoveBlock;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.FormingDieBlock;
import io.github.tki_sor.veilmatics.server.WireMillBlock;
import io.github.tki_sor.veilmatics.server.WindingHeadBlock;
import io.github.tki_sor.veilmatics.server.AlternatorBlock;
import io.github.tki_sor.veilmatics.server.RotorBedBlock;
import io.github.tki_sor.veilmatics.server.FieldCoilBlock;
import io.github.tki_sor.veilmatics.server.RotorTakeoffBlock;
import io.github.tki_sor.veilmatics.server.WindMastBlock;
import io.github.tki_sor.veilmatics.server.SwitchyardBlock;
import io.github.tki_sor.veilmatics.server.InertiaBlock;
import io.github.tki_sor.veilmatics.server.EngineHouseBlock;
import io.github.tki_sor.veilmatics.server.SteamTrainBlock;
import io.github.tki_sor.veilmatics.server.MillwheelBlock;
import io.github.tki_sor.veilmatics.server.EnginePumpBlock;
import io.github.tki_sor.veilmatics.server.PneumaticBlock;
import io.github.tki_sor.veilmatics.server.GearCaseBlock;
import io.github.tki_sor.veilmatics.server.WindFootBlock;
import io.github.tki_sor.veilmatics.server.WindSailBlock;
import io.github.tki_sor.veilmatics.server.SailBearingBlock;
import io.github.tki_sor.veilmatics.server.StripPayoffBlock;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.LavaLadleBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import io.github.tki_sor.veilmatics.server.DamPlant;
import io.github.tki_sor.veilmatics.server.ReservoirEntity;
import io.github.tki_sor.veilmatics.server.WarehouseBlock;
import io.github.tki_sor.veilmatics.server.WarehouseStock;
import io.github.tki_sor.veilmatics.server.WarehouseGate;
import io.github.tki_sor.veilmatics.server.CondenserBody;
import io.github.tki_sor.veilmatics.server.CoastalStillBlock;
import io.github.tki_sor.veilmatics.server.DistillationBody;
import io.github.tki_sor.veilmatics.server.SteamCondenserBlock;
import io.github.tki_sor.veilmatics.server.GlassworksBlock;
import io.github.tki_sor.veilmatics.server.BrineWorksBlock;
import io.github.tki_sor.veilmatics.server.BrineWorksEntity;
import io.github.tki_sor.veilmatics.server.GlassworksEntity;
import io.github.tki_sor.veilmatics.server.SteamReservoirBlock;
import io.github.tki_sor.veilmatics.server.SteamGallery;
import io.github.tki_sor.veilmatics.server.WellGalleryBlock;
import io.github.tki_sor.veilmatics.server.WellGalleryEntity;
import io.github.tki_sor.veilmatics.server.WaterworksEntity;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock;
import io.github.tki_sor.veilmatics.server.WashGalleryBlock;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.server.CisternBlock;
import io.github.tki_sor.veilmatics.server.CisternValveBlock;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.server.RainCrownBlock;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import io.github.tki_sor.veilmatics.server.DoseMeter;
import io.github.tki_sor.veilmatics.server.DoseMeterBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitch;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.LandingHeadBlock;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.WetTowerBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock;
import io.github.tki_sor.veilmatics.server.AzimuthTileBlock;
import io.github.tki_sor.veilmatics.server.BayPanelBlock;
import io.github.tki_sor.veilmatics.server.PierColumnBlock;
import io.github.tki_sor.veilmatics.server.SleevedPierBlock;
import io.github.tki_sor.veilmatics.server.GalleryStepsBlock;
import io.github.tki_sor.veilmatics.server.GalleryTrussBlock;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.RollCastingBlock;
import io.github.tki_sor.veilmatics.server.CasingPressBlock;
import io.github.tki_sor.veilmatics.server.CasingDie;
import io.github.tki_sor.veilmatics.server.MergeGateBlock;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.SpurArmEntity;
import io.github.tki_sor.veilmatics.server.CraneIndexerBlock;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.CraneStopEntity;
import io.github.tki_sor.veilmatics.server.PointStandBlock;
import io.github.tki_sor.veilmatics.server.PointStandEntity;
import io.github.tki_sor.veilmatics.server.TipplerPart;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import io.github.tki_sor.veilmatics.server.ShuttleDockBlock;
import io.github.tki_sor.veilmatics.server.ConduitBlock;
import io.github.tki_sor.veilmatics.server.PlantServiceFrame;
import io.github.tki_sor.veilmatics.server.ConduitEntity;
import io.github.tki_sor.veilmatics.server.WaysideLoaderBlock;
import io.github.tki_sor.veilmatics.server.LoadingYokeBlock;
import io.github.tki_sor.veilmatics.server.DispatchMastBlock;
import io.github.tki_sor.veilmatics.server.RopeTurnBlock;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.FreightGateBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherEntity;
import io.github.tki_sor.veilmatics.server.RestockGaugeBlock;
import io.github.tki_sor.veilmatics.server.RestockGaugeEntity;
import io.github.tki_sor.veilmatics.server.FreightHubBlock;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import io.github.tki_sor.veilmatics.server.FreightGalleryBlock;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
import io.github.tki_sor.veilmatics.server.RopewayStationBlock;
import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.MoonPostBlock;
import io.github.tki_sor.veilmatics.server.MoonPostEntity;
import io.github.tki_sor.veilmatics.server.PrismMirrorBlock;
import io.github.tki_sor.veilmatics.server.PrismSelectorBlock;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.server.HeronLampBlock;
import io.github.tki_sor.veilmatics.server.WorkLampBlock;
import io.github.tki_sor.veilmatics.server.YardLightBlock;
import io.github.tki_sor.veilmatics.server.InsetLampBlock;
import io.github.tki_sor.veilmatics.server.PalletRackBlock;
import io.github.tki_sor.veilmatics.server.PalletRackEntity;
import io.github.tki_sor.veilmatics.server.CaseRollerBlock;
import io.github.tki_sor.veilmatics.server.CaseRollerEntity;
import io.github.tki_sor.veilmatics.server.JigTableBlock;
import io.github.tki_sor.veilmatics.server.AssemblyGantryBlock;
import io.github.tki_sor.veilmatics.server.LocatorTableBlock;
import io.github.tki_sor.veilmatics.server.LocatorTableEntity;
import io.github.tki_sor.veilmatics.server.DieDrumBlock;
import io.github.tki_sor.veilmatics.server.OrderRackBlock;
import io.github.tki_sor.veilmatics.server.OrderRackEntity;
import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.KitTrussBlock;
import io.github.tki_sor.veilmatics.server.PreassemblyHeadBlock;
import io.github.tki_sor.veilmatics.server.AssemblyIndexerBlock;
import io.github.tki_sor.veilmatics.server.IndexCarrier;
import io.github.tki_sor.veilmatics.server.AssemblyOutfeedBlock;
import io.github.tki_sor.veilmatics.server.PreassemblyHeadEntity;
import io.github.tki_sor.veilmatics.server.AssemblyOutfeedEntity;
import io.github.tki_sor.veilmatics.server.DieDrumEntity;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity;
import io.github.tki_sor.veilmatics.server.StockCarouselBlock;
import io.github.tki_sor.veilmatics.server.StockCarouselEntity;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.RotaryGripperItem;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.server.DispatchTableBlock;
import io.github.tki_sor.veilmatics.server.DispatchTableEntity;
import io.github.tki_sor.veilmatics.server.StackerBlock;
import io.github.tki_sor.veilmatics.server.StackerEntity;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.server.TwinOutfeedBlock;
import io.github.tki_sor.veilmatics.server.TwinOutfeedEntity;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
import io.github.tki_sor.veilmatics.server.CrystalRetortBlock;
import io.github.tki_sor.veilmatics.server.OpticalPolisherBlock;
import io.github.tki_sor.veilmatics.server.OpticalSpindleBlock;
import io.github.tki_sor.veilmatics.server.BucketDockBlock;
import io.github.tki_sor.veilmatics.server.PlatingBathBlock;
import io.github.tki_sor.veilmatics.server.GlassKilnBlock;
import io.github.tki_sor.veilmatics.server.AnnealingRollBlock;
import io.github.tki_sor.veilmatics.server.CoolingHoodBlock;
import io.github.tki_sor.veilmatics.server.DraughtDuctBlock;
import io.github.tki_sor.veilmatics.server.CoppiceMillBlock;
import io.github.tki_sor.veilmatics.server.CanopyOpticBlock;
import io.github.tki_sor.veilmatics.server.CoppiceBedBlock;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
import io.github.tki_sor.veilmatics.server.ShaftClutchBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.server.ShaftForkBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.StockGateEntity;
import io.github.tki_sor.veilmatics.server.StockSensorBlock;
import io.github.tki_sor.veilmatics.server.IndustrialGenerator;
import io.github.tki_sor.veilmatics.server.ValleyGenerator;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.biome.BiomeSource;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MeteredFeederBlock;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import io.github.tki_sor.veilmatics.server.DocketRun;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import io.github.tki_sor.veilmatics.server.AnalyzerEntity;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.PhaseLensBlock;
import io.github.tki_sor.veilmatics.server.SampleCarouselBlock;
import io.github.tki_sor.veilmatics.server.SampleCarouselEntity;
import io.github.tki_sor.veilmatics.server.SampleTrackBlock;
import io.github.tki_sor.veilmatics.server.PickingBenchBlock;
import io.github.tki_sor.veilmatics.server.PickingEntity;
import io.github.tki_sor.veilmatics.server.BandingBlock;
import io.github.tki_sor.veilmatics.server.BandingEntity;
import io.github.tki_sor.veilmatics.server.MoonCellGeneratorBlock;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.MoonLensBlock;
import io.github.tki_sor.veilmatics.server.CellDockBlock;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.MoonCarouselBlock;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.LunariumStore;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.WorkshopBlockItem;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 工业设备、材料与创造模式标签页。 */
import io.github.tki_sor.veilmatics.server.RailTankCart;
import io.github.tki_sor.veilmatics.server.RailTankItem;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.resources.ResourceKey;

public final class ContentRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Veilmatics.MOD_ID);
    private static final DeferredRegister.Items ITEMS = new WorkshopBlockItem.Items(Veilmatics.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Veilmatics.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FlowChart>> HYDROGRAM =
            COMPONENTS.registerComponentType("hydrogram", b -> b
                    .persistent(FlowChartItem.CODEC).networkSynchronized(FlowChartItem.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShiftCardItem.Card>> SHIFT_REPORT =
            COMPONENTS.registerComponentType("shift_report", b -> b
                    .persistent(ShiftCardItem.CODEC).networkSynchronized(ShiftCardItem.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DemandTape>> DEMAND_TAPE =
            COMPONENTS.registerComponentType("demand_tape", b -> b
                    .persistent(DemandSlipItem.CODEC).networkSynchronized(DemandSlipItem.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TraceRoll>> CONTACT_CHART =
            COMPONENTS.registerComponentType("contact_chart", b -> b
                    .persistent(TraceRollItem.CODEC).networkSynchronized(TraceRollItem.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CamScore>> CAM_PATTERN =
            COMPONENTS.registerComponentType("cam_pattern", b -> b
                    .persistent(Codec.intRange(0, CamScore.MASK).xmap(CamScore::new, CamScore::word))
                    .networkSynchronized(ByteBufCodecs.VAR_INT.map(CamScore::new, CamScore::word)));
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Veilmatics.MOD_ID);

    public static final DeferredBlock<RotatedPillarBlock> SHAFT = BLOCKS.registerBlock(
            "shaft", DriveBlock::shaft, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2.0F, 5.0F).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<ShaftClutchBlock> SHAFT_CLUTCH = BLOCKS.registerBlock(
            "shaft_clutch", ShaftClutchBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredBlock<ShaftElbowBlock> SHAFT_ELBOW = BLOCKS.registerBlock(
            "shaft_elbow", ShaftElbowBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredBlock<ShaftForkBlock> SHAFT_FORK = BLOCKS.registerBlock(
            "shaft_fork", ShaftForkBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredBlock<RotatedPillarBlock> WATER_WHEEL = BLOCKS.registerBlock(
            "water_wheel", DriveBlock::waterWheel, p -> p.mapColor(MapColor.WOOD).sound(BlockSoundSets.WOOD)
                    .strength(2.0F, 3.0F).noOcclusion());
    public static final DeferredBlock<MechanicalPressBlock> MECHANICAL_PRESS = BLOCKS.registerBlock(
            "mechanical_press", MechanicalPressBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());

    public static final DeferredBlock<TransportBlock.Belt> BELT = BLOCKS.registerBlock(
            "belt", TransportBlock.Belt::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<LotGateBlock> LOT_GATE = BLOCKS.registerBlock(
            "lot_gate", LotGateBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<PairingDrumBlock> PAIRING_DRUM = BLOCKS.registerBlock(
            "pairing_drum", PairingDrumBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<TransportBlock.Splitter> SPLITTER = BLOCKS.registerBlock(
            "splitter", TransportBlock.Splitter::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<TransportBlock> CHUTE = BLOCKS.registerBlock(
            "chute", TransportBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<TransportBlock.Lift> MECHANICAL_LIFT = BLOCKS.registerBlock(
            "mechanical_lift", TransportBlock.Lift::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<LandingHeadBlock> LANDING_HEAD = BLOCKS.registerBlock(
            "landing_head", LandingHeadBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Veilmatics.MOD_ID);
    private static final DeferredRegister<EntityType<?>> VEHICLES =
            DeferredRegister.create(Registries.ENTITY_TYPE,Veilmatics.MOD_ID);
    public static final DeferredHolder<EntityType<?>,EntityType<RailTankCart>> RAIL_TANK_CART =
            VEHICLES.register("rail_tank_cart",id->EntityType.Builder.of(RailTankCart::new,MobCategory.MISC)
                    .sized(.98f,.7f).clientTrackingRange(8).updateInterval(3)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE,id)));
    public static final DeferredBlock<RailTankCart.Hull> RAIL_TANK_HULL =
            BLOCKS.registerBlock("rail_tank_hull",RailTankCart.Hull::new,p->p.strength(-1,3600000).noOcclusion());
    public static final DeferredItem<RailTankItem> RAIL_TANK_CART_ITEM =
            ITEMS.registerItem("rail_tank_cart",RailTankItem::new,p->p.stacksTo(1));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TransportBlockEntity>> TRANSPORT =
            ENTITIES.register("transport", () -> new BlockEntityType<>(TransportBlockEntity::new,
                    BELT.get(), CHUTE.get(), SPLITTER.get(), LOT_GATE.get(), PAIRING_DRUM.get(),
                    MECHANICAL_LIFT.get(), LANDING_HEAD.get()));

    public static final DeferredItem<BlockItem> LOT_GATE_ITEM = ITEMS.registerSimpleBlockItem(LOT_GATE);
    public static final DeferredItem<BlockItem> PAIRING_DRUM_ITEM = ITEMS.registerSimpleBlockItem(PAIRING_DRUM);
    public static final DeferredItem<BlockItem> SPLITTER_ITEM = ITEMS.registerSimpleBlockItem(SPLITTER);
    public static final DeferredBlock<FuelBalancerBlock> FUEL_BALANCER = BLOCKS.registerBlock(
            "fuel_balancer", FuelBalancerBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FUEL_BALANCER_ITEM = ITEMS.registerSimpleBlockItem(FUEL_BALANCER);
    public static final DeferredItem<BlockItem> BELT_ITEM = ITEMS.registerItem(
            "belt", p -> new TransportBlock.BeltItem(BELT.get(), p.useBlockDescriptionPrefix()));
    public static final DeferredItem<BlockItem> CHUTE_ITEM = ITEMS.registerSimpleBlockItem(CHUTE);
    public static final DeferredItem<BlockItem> LANDING_HEAD_ITEM = ITEMS.registerSimpleBlockItem(LANDING_HEAD);
    public static final DeferredItem<BlockItem> MECHANICAL_LIFT_ITEM = ITEMS.registerSimpleBlockItem(MECHANICAL_LIFT);
    public static final DeferredItem<BlockItem> SHAFT_ITEM = ITEMS.registerSimpleBlockItem(SHAFT);
    public static final DeferredItem<BlockItem> SHAFT_CLUTCH_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_CLUTCH);
    public static final DeferredItem<BlockItem> SHAFT_ELBOW_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_ELBOW);
    public static final DeferredItem<BlockItem> SHAFT_FORK_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_FORK);
    public static final DeferredItem<BlockItem> WATER_WHEEL_ITEM = ITEMS.registerSimpleBlockItem(WATER_WHEEL);
    public static final DeferredItem<BlockItem> MECHANICAL_PRESS_ITEM = ITEMS.registerSimpleBlockItem(MECHANICAL_PRESS);
    public static final DeferredItem<Item> IRON_PLATE = ITEMS.registerSimpleItem("iron_plate");
    public static final DeferredItem<Item> IRON_BLANK = ITEMS.registerSimpleItem("iron_blank");
    public static final DeferredItem<io.github.tki_sor.veilmatics.server.SignalWireItem> SIGNAL_WIRE =
            ITEMS.registerItem("signal_wire", io.github.tki_sor.veilmatics.server.SignalWireItem::new);
    public static final DeferredItem<Item> COPPER_WIRE = ITEMS.registerSimpleItem("copper_wire");
    public static final DeferredItem<Item> STEEL_GEAR = ITEMS.registerSimpleItem("steel_gear");
    public static final DeferredItem<Item> MOTOR_COIL = ITEMS.registerSimpleItem("motor_coil");
    public static final DeferredItem<Item> COPPER_STRIP = ITEMS.registerSimpleItem("copper_strip");
    public static final DeferredItem<Item> MACHINE_CASING = ITEMS.registerSimpleItem("machine_casing");
    public static final DeferredItem<Item> CONTROL_CIRCUIT = ITEMS.registerSimpleItem("control_circuit");
    public static final DeferredItem<Item> LOAD_SPECIMEN = ITEMS.registerSimpleItem("load_specimen");
    public static final DeferredItem<Item> INDUCTION_SPECIMEN = ITEMS.registerSimpleItem("induction_specimen");
    public static final DeferredItem<Item> PRECISION_BEARING = ITEMS.registerSimpleItem("precision_bearing");

    public static final DeferredBlock<MoonInfuserBlock> MOON_INFUSER = BLOCKS.registerBlock(
            "moon_infuser", MoonInfuserBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion()
                    .lightLevel(state -> state.getValue(MoonInfuserBlock.CHARGE)));
    public static final DeferredItem<BlockItem> MOON_INFUSER_ITEM = ITEMS.registerSimpleBlockItem(MOON_INFUSER);
    public static final DeferredItem<Item> MOON_STEEL = ITEMS.registerSimpleItem("moon_steel");

    public static final DeferredBlock<AlloyFurnaceBlock> ALLOY_FURNACE = BLOCKS.registerBlock(
            "alloy_furnace", AlloyFurnaceBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE)
                    .lightLevel(state -> state.getValue(AlloyFurnaceBlock.HEAT) * 3));
    public static final DeferredItem<BlockItem> ALLOY_FURNACE_ITEM = ITEMS.registerSimpleBlockItem(ALLOY_FURNACE);
    public static final DeferredItem<Item> STEEL_PLATE = ITEMS.registerSimpleItem("steel_plate");
    public static final DeferredItem<Item> MOON_DRIVE = ITEMS.registerSimpleItem("moon_drive");
    public static final DeferredItem<Item> MOON_CELL = ITEMS.registerSimpleItem("moon_cell");
    public static final DeferredItem<Item> CHARGED_MOON_CELL = ITEMS.registerSimpleItem("charged_moon_cell");

    public static final DeferredBlock<MoonResonatorBlock> MOON_RESONATOR = BLOCKS.registerBlock(
            "moon_resonator", MoonResonatorBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE));
    public static final DeferredItem<BlockItem> MOON_RESONATOR_ITEM = ITEMS.registerSimpleBlockItem(MOON_RESONATOR);
    public static final DeferredBlock<SurplusCoilBlock> SURPLUS_COIL = BLOCKS.registerBlock(
            "surplus_coil", SurplusCoilBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SURPLUS_COIL_ITEM = ITEMS.registerSimpleBlockItem(SURPLUS_COIL);

    public static final DeferredBlock<SluiceBlock> SLUICE = BLOCKS.registerBlock(
            "sluice", SluiceBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredItem<BlockItem> SLUICE_ITEM = ITEMS.registerSimpleBlockItem(SLUICE);

    public static final DeferredBlock<SteamGeneratorBlock> STEAM_GENERATOR = BLOCKS.registerBlock(
            "steam_generator", SteamGeneratorBlock::new, ContentRegistry::machine);
    public static final DeferredBlock<ConduitBlock> CONDUIT = BLOCKS.registerBlock(
            "conduit", ConduitBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(1.5F, 4.0F).pushReaction(PushReaction.IMMOVEABLE).dynamicShape().noOcclusion());
    public static final DeferredBlock<SleevedPierBlock> SLEEVED_PIER = BLOCKS.registerBlock(
            "sleeved_pier", SleevedPierBlock::new, p -> machine(p).dynamicShape().noOcclusion());
    public static final DeferredBlock<PlantServiceFrame> PLANT_SERVICE_FRAME=BLOCKS.registerBlock(
            "plant_service_frame",PlantServiceFrame::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PLANT_SERVICE_FRAME_ITEM=ITEMS.registerSimpleBlockItem(PLANT_SERVICE_FRAME);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ConduitEntity>> CONDUIT_ENTITY =
            ENTITIES.register("conduit", () -> new BlockEntityType<>(ConduitEntity::new, CONDUIT.get(), SLEEVED_PIER.get(), PLANT_SERVICE_FRAME.get()));

    public static final DeferredBlock<PowerCableBlock> POWER_CABLE = BLOCKS.registerBlock(
            "power_cable", PowerCableBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(1.5F, 4.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<ElectricWorkshopBlock> ELECTROLYSIS_CELL = BLOCKS.registerBlock(
            "electrolysis_cell", ElectricWorkshopBlock::electrolysis, p -> machine(p).noOcclusion());
    public static final DeferredBlock<ElectricWorkshopBlock> ARCANE_ASSEMBLER = BLOCKS.registerBlock(
            "arcane_assembler", ElectricWorkshopBlock::assembly, p -> machine(p).noOcclusion());

    public static final DeferredItem<BlockItem> STEAM_GENERATOR_ITEM = ITEMS.registerSimpleBlockItem(STEAM_GENERATOR);
    public static final DeferredItem<BlockItem> POWER_CABLE_ITEM = ITEMS.registerSimpleBlockItem(POWER_CABLE);
    public static final DeferredItem<BlockItem> ELECTROLYSIS_CELL_ITEM = ITEMS.registerSimpleBlockItem(ELECTROLYSIS_CELL);
    public static final DeferredItem<Item> ETCHED_CRYSTAL = ITEMS.registerSimpleItem("etched_crystal");
    public static final DeferredItem<Item> ARCANE_CHIP = ITEMS.registerSimpleItem("arcane_chip");
    public static final DeferredItem<Item> RESONANT_FLUX = ITEMS.registerSimpleItem("resonant_flux");
    public static final DeferredItem<GeologicSamplerItem> GEOLOGIC_SAMPLER = ITEMS.registerItem(
            "geologic_sampler", GeologicSamplerItem::new);
    public static final DeferredItem<BlockItem> ARCANE_ASSEMBLER_ITEM = ITEMS.registerSimpleBlockItem(ARCANE_ASSEMBLER);

    public static final DeferredBlock<PowerDisconnectBlock> POWER_DISCONNECT = BLOCKS.registerBlock(
            "power_disconnect", PowerDisconnectBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> POWER_DISCONNECT_ITEM = ITEMS.registerSimpleBlockItem(POWER_DISCONNECT);
    public static final DeferredBlock<FeederGovernorBlock> FEEDER_GOVERNOR = BLOCKS.registerBlock(
            "feeder_governor", FeederGovernorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FEEDER_GOVERNOR_ITEM = ITEMS.registerSimpleBlockItem(FEEDER_GOVERNOR);
    public static final DeferredBlock<ThermalBreakerBlock> THERMAL_BREAKER = BLOCKS.registerBlock(
            "thermal_breaker", ThermalBreakerBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> THERMAL_BREAKER_ITEM = ITEMS.registerSimpleBlockItem(THERMAL_BREAKER);
    public static final DeferredBlock<WireBridgeBlock> WIRE_BRIDGE = BLOCKS.registerBlock(
            "wire_bridge", WireBridgeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WIRE_BRIDGE_ITEM = ITEMS.registerSimpleBlockItem(WIRE_BRIDGE);
    public static final DeferredBlock<SupplyYokeBlock> SUPPLY_YOKE = BLOCKS.registerBlock(
            "supply_yoke", SupplyYokeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SUPPLY_YOKE_ITEM = ITEMS.registerSimpleBlockItem(SUPPLY_YOKE);
    public static final DeferredBlock<SpanMastBlock> SPAN_MAST = BLOCKS.registerBlock(
            "span_mast", SpanMastBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPAN_MAST_ITEM = ITEMS.registerSimpleBlockItem(SPAN_MAST);
    public static final DeferredBlock<WindingBlock> LINE_WINDING = BLOCKS.registerBlock(
            "line_winding", WindingBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LINE_WINDING_ITEM = ITEMS.registerSimpleBlockItem(LINE_WINDING);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MastHead>> MAST_HEAD =
            ENTITIES.register("mast_head", () -> new BlockEntityType<>(MastHead::new, SPAN_MAST.get(), LINE_WINDING.get()));

    public static final DeferredBlock<GravityWinchBlock> GRAVITY_WINCH = BLOCKS.registerBlock(
            "gravity_winch", GravityWinchBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GRAVITY_WINCH_ITEM = ITEMS.registerSimpleBlockItem(GRAVITY_WINCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Counterweight>> COUNTERWEIGHT =
            ENTITIES.register("counterweight", () -> new BlockEntityType<>(Counterweight::new, GRAVITY_WINCH.get()));
    public static final DeferredBlock<WeightFrameBlock> WEIGHT_FRAME = BLOCKS.registerBlock(
            "weight_frame", WeightFrameBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WEIGHT_FRAME_ITEM = ITEMS.registerSimpleBlockItem(WEIGHT_FRAME);
    public static final DeferredBlock<SunwellBlock> SUNWELL = BLOCKS.registerBlock(
            "sunwell", SunwellBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SUNWELL_ITEM = ITEMS.registerSimpleBlockItem(SUNWELL);
    public static final DeferredBlock<SunRiserBlock> SUN_RISER = BLOCKS.registerBlock(
            "sun_riser", SunRiserBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SUN_RISER_ITEM = ITEMS.registerSimpleBlockItem(SUN_RISER);
    public static final DeferredBlock<SunRiserBlock.Crown> SUN_CROWN = BLOCKS.registerBlock(
            "sun_crown", SunRiserBlock.Crown::new, p -> machine(p).noOcclusion()
                    .lightLevel(SunRiserBlock.Crown::brightness));
    public static final DeferredItem<BlockItem> SUN_CROWN_ITEM = ITEMS.registerSimpleBlockItem(SUN_CROWN);
    public static final DeferredBlock<HeliostatBlock> HELIOSTAT = BLOCKS.registerBlock(
            "heliostat", HeliostatBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HELIOSTAT_ITEM = ITEMS.registerSimpleBlockItem(HELIOSTAT);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HeliostatBlock.Mount>> SUN_GIMBAL =
            ENTITIES.register("sun_gimbal", () -> new BlockEntityType<>(HeliostatBlock.Mount::new, HELIOSTAT.get()));
    public static final DeferredBlock<MoonLensBlock> MOON_LENS = BLOCKS.registerBlock(
            "moon_lens", MoonLensBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MOON_LENS_ITEM = ITEMS.registerSimpleBlockItem(MOON_LENS);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MoonLensBlock.Eye>> MOON_EYE =
            ENTITIES.register("moon_eye", () -> new BlockEntityType<>(MoonLensBlock.Eye::new, MOON_LENS.get()));
    public static final DeferredBlock<CellDockBlock> CELL_DOCK = BLOCKS.registerBlock(
            "cell_dock", CellDockBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CELL_DOCK_ITEM = ITEMS.registerSimpleBlockItem(CELL_DOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CellDockEntity>> CELL_DOCK_LIFT =
            ENTITIES.register("cell_dock_lift", () -> new BlockEntityType<>(CellDockEntity::new, CELL_DOCK.get()));
    public static final DeferredBlock<CellRackBlock> CELL_RACK = BLOCKS.registerBlock(
            "cell_rack", CellRackBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CELL_RACK_ITEM = ITEMS.registerSimpleBlockItem(CELL_RACK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CellRackBlock.Shelf>> CELL_SHELF =
            ENTITIES.register("cell_shelf", () -> new BlockEntityType<>(CellRackBlock.Shelf::new, CELL_RACK.get()));
    public static final DeferredBlock<MoonCarouselBlock> MOON_CAROUSEL = BLOCKS.registerBlock(
            "moon_carousel", MoonCarouselBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MOON_CAROUSEL_ITEM = ITEMS.registerSimpleBlockItem(MOON_CAROUSEL);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MoonCarouselBlock.Rotor>> MOON_ROTOR =
            ENTITIES.register("moon_rotor", () -> new BlockEntityType<>(MoonCarouselBlock.Rotor::new, MOON_CAROUSEL.get()));
    public static final DeferredBlock<DuskGlassBlock> DUSK_GLASS = BLOCKS.registerBlock(
            "dusk_glass", DuskGlassBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DUSK_GLASS_ITEM = ITEMS.registerSimpleBlockItem(DUSK_GLASS);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SandReservoir>> SAND_RESERVOIR =
            ENTITIES.register("sand_reservoir", () -> new BlockEntityType<>(SandReservoir::new, DUSK_GLASS.get()));
    public static final DeferredBlock<DemandWatchBlock> DEMAND_WATCH = BLOCKS.registerBlock(
            "demand_watch", DemandWatchBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DEMAND_WATCH_ITEM = ITEMS.registerSimpleBlockItem(DEMAND_WATCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DemandDial>> DEMAND_DIAL =
            ENTITIES.register("demand_dial", () -> new BlockEntityType<>(DemandDial::new, DEMAND_WATCH.get()));

    public static final DeferredBlock<WireMillBlock> WIRE_MILL = BLOCKS.registerBlock(
            "wire_mill", WireMillBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WIRE_MILL_ITEM = ITEMS.registerSimpleBlockItem(WIRE_MILL);
    public static final DeferredBlock<AlternatorBlock> SHAFT_ALTERNATOR = BLOCKS.registerBlock("shaft_alternator", AlternatorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHAFT_ALTERNATOR_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_ALTERNATOR);
    public static final DeferredBlock<RotorBedBlock> ROTOR_BED = BLOCKS.registerBlock("rotor_bed", RotorBedBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROTOR_BED_ITEM = ITEMS.registerSimpleBlockItem(ROTOR_BED);
    public static final DeferredBlock<SwitchyardBlock.Incoming> INCOMING_FEEDER = BLOCKS.registerBlock("incoming_feeder",SwitchyardBlock.Incoming::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INCOMING_FEEDER_ITEM = ITEMS.registerSimpleBlockItem(INCOMING_FEEDER);
    public static final DeferredBlock<SwitchyardBlock.Core> SWITCHBOARD = BLOCKS.registerBlock("switchboard",SwitchyardBlock.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SWITCHBOARD_ITEM = ITEMS.registerSimpleBlockItem(SWITCHBOARD);
    public static final DeferredBlock<SwitchyardBlock.Cell> STORAGE_BAY = BLOCKS.registerBlock("storage_bay",SwitchyardBlock.Cell::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STORAGE_BAY_ITEM = ITEMS.registerSimpleBlockItem(STORAGE_BAY);
    public static final DeferredBlock<SwitchyardBlock> BUS_WINDING = BLOCKS.registerBlock("bus_winding",SwitchyardBlock::winding,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BUS_WINDING_ITEM = ITEMS.registerSimpleBlockItem(BUS_WINDING);
    public static final DeferredBlock<SwitchyardBlock.Feeder> OUTGOING_FEEDER = BLOCKS.registerBlock("outgoing_feeder",SwitchyardBlock.Feeder::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> OUTGOING_FEEDER_ITEM = ITEMS.registerSimpleBlockItem(OUTGOING_FEEDER);
    public static final DeferredBlock<WindMastBlock> WIND_MAST = BLOCKS.registerBlock("wind_mast", WindMastBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WIND_MAST_ITEM = ITEMS.registerSimpleBlockItem(WIND_MAST);
    public static final DeferredBlock<MillwheelBlock.Main> WHEEL_BEARING=BLOCKS.registerBlock("wheel_bearing",MillwheelBlock.Main::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_BEARING_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_BEARING);
    public static final DeferredBlock<MillwheelBlock.Bearing> WHEEL_AXLE=BLOCKS.registerBlock("wheel_axle",MillwheelBlock.Bearing::axle,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_AXLE_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_AXLE);
    public static final DeferredBlock<MillwheelBlock.Spoke> WHEEL_SPOKE=BLOCKS.registerBlock("wheel_spoke",MillwheelBlock.Spoke::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_SPOKE_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_SPOKE);
    public static final DeferredBlock<MillwheelBlock.Face> WHEEL_BUCKET=BLOCKS.registerBlock("wheel_bucket",MillwheelBlock.Face::bucket,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_BUCKET_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_BUCKET);
    public static final DeferredBlock<MillwheelBlock.Face> WHEEL_NOZZLE=BLOCKS.registerBlock("wheel_nozzle",MillwheelBlock.Face::nozzle,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_NOZZLE_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_NOZZLE);
    public static final DeferredBlock<MillwheelBlock.Face> WHEEL_TAILRACE=BLOCKS.registerBlock("wheel_tailrace",MillwheelBlock.Face::tail,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_TAILRACE_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_TAILRACE);
    public static final DeferredBlock<MillwheelBlock.Face> WHEEL_SHAFT_END=BLOCKS.registerBlock("wheel_shaft_end",MillwheelBlock.Face::shaft,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WHEEL_SHAFT_END_ITEM=ITEMS.registerSimpleBlockItem(WHEEL_SHAFT_END);
    public static final DeferredBlock<QuenchParts> QUENCH_RAIL=BLOCKS.registerBlock("quench_rail",QuenchParts::rail,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_RAIL_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_RAIL);
    public static final DeferredBlock<QuenchParts.Face> QUENCH_DRAIN=BLOCKS.registerBlock("quench_drain",QuenchParts.Face::drain,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_DRAIN_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_DRAIN);
    public static final DeferredBlock<QuenchParts.Face> FORGE_PICKUP=BLOCKS.registerBlock("forge_pickup",QuenchParts.Face::pickup,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_PICKUP_ITEM=ITEMS.registerSimpleBlockItem(FORGE_PICKUP);
    public static final DeferredBlock<RotaryParts.Face> THROUGH_BEARING=BLOCKS.registerBlock("through_bearing",RotaryParts.Face::through,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> THROUGH_BEARING_ITEM=ITEMS.registerSimpleBlockItem(THROUGH_BEARING);
    public static final DeferredBlock<RotaryParts.Contactor> FIELD_CONTACTOR=BLOCKS.registerBlock("field_contactor",RotaryParts.Contactor::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FIELD_CONTACTOR_ITEM=ITEMS.registerSimpleBlockItem(FIELD_CONTACTOR);
    public static final DeferredBlock<RotaryParts.Bearing> DYNAMO_BEARING=BLOCKS.registerBlock("dynamo_bearing",RotaryParts.Bearing::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DYNAMO_BEARING_ITEM=ITEMS.registerSimpleBlockItem(DYNAMO_BEARING);
    public static final DeferredBlock<RotaryParts.Axial> ARMATURE_STACK=BLOCKS.registerBlock("armature_stack",RotaryParts.Axial::hub,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ARMATURE_STACK_ITEM=ITEMS.registerSimpleBlockItem(ARMATURE_STACK);
    public static final DeferredBlock<RotaryParts> ARMATURE_CHEEK=BLOCKS.registerBlock("armature_cheek",RotaryParts::cheek,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ARMATURE_CHEEK_ITEM=ITEMS.registerSimpleBlockItem(ARMATURE_CHEEK);
    public static final DeferredBlock<RotaryParts.Face> DYNAMO_TAIL_BEARING=BLOCKS.registerBlock("dynamo_tail_bearing",RotaryParts.Face::tail,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DYNAMO_TAIL_BEARING_ITEM=ITEMS.registerSimpleBlockItem(DYNAMO_TAIL_BEARING);
    public static final DeferredBlock<RotaryParts.Face> FIELD_POLE=BLOCKS.registerBlock("field_pole",RotaryParts.Face::pole,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FIELD_POLE_ITEM=ITEMS.registerSimpleBlockItem(FIELD_POLE);
    public static final DeferredBlock<RotaryParts> RETURN_YOKE=BLOCKS.registerBlock("return_yoke",RotaryParts::yoke,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RETURN_YOKE_ITEM=ITEMS.registerSimpleBlockItem(RETURN_YOKE);
    public static final DeferredBlock<RotaryParts.Axial> WOUND_YOKE=BLOCKS.registerBlock("wound_yoke",RotaryParts.Axial::coil,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WOUND_YOKE_ITEM=ITEMS.registerSimpleBlockItem(WOUND_YOKE);
    public static final DeferredBlock<RotaryParts.Brush> DYNAMO_BRUSH=BLOCKS.registerBlock("dynamo_brush",RotaryParts.Brush::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DYNAMO_BRUSH_ITEM=ITEMS.registerSimpleBlockItem(DYNAMO_BRUSH);
    public static final DeferredBlock<ReheatParts.Charger> HEARTH_CHARGER=BLOCKS.registerBlock("hearth_charger",ReheatParts.Charger::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_CHARGER_ITEM=ITEMS.registerSimpleBlockItem(HEARTH_CHARGER);
    public static final DeferredBlock<ReheatParts> HEARTH_LIFT=BLOCKS.registerBlock("hearth_lift",ReheatParts::lift,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_LIFT_ITEM=ITEMS.registerSimpleBlockItem(HEARTH_LIFT);
    public static final DeferredBlock<ReheatParts> WALKING_HEARTH=BLOCKS.registerBlock("walking_hearth",ReheatParts::floor,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WALKING_HEARTH_ITEM=ITEMS.registerSimpleBlockItem(WALKING_HEARTH);
    public static final DeferredBlock<ReheatParts.Port> HEARTH_FIREBOX=BLOCKS.registerBlock("hearth_firebox",ReheatParts.Port::firebox,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_FIREBOX_ITEM=ITEMS.registerSimpleBlockItem(HEARTH_FIREBOX);
    public static final DeferredBlock<ReheatParts> SOAK_ARCH=BLOCKS.registerBlock("soak_arch",ReheatParts::hood,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SOAK_ARCH_ITEM=ITEMS.registerSimpleBlockItem(SOAK_ARCH);
    public static final DeferredBlock<ReheatParts.Port> HEARTH_EXIT=BLOCKS.registerBlock("hearth_exit",ReheatParts.Port::exit,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_EXIT_ITEM=ITEMS.registerSimpleBlockItem(HEARTH_EXIT);
    public static final DeferredBlock<QuenchParts.Hook> QUENCH_HOOK=BLOCKS.registerBlock("quench_hook",QuenchParts.Hook::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_HOOK_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_HOOK);
    public static final DeferredBlock<QuenchParts> QUENCH_TROUGH=BLOCKS.registerBlock("quench_trough",QuenchParts::trough,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_TROUGH_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_TROUGH);
    public static final DeferredBlock<QuenchParts.Face> QUENCH_MANIFOLD=BLOCKS.registerBlock("quench_manifold",QuenchParts.Face::manifold,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_MANIFOLD_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_MANIFOLD);
    public static final DeferredBlock<QuenchParts.Face> QUENCH_APRON=BLOCKS.registerBlock("quench_apron",QuenchParts.Face::apron,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUENCH_APRON_ITEM=ITEMS.registerSimpleBlockItem(QUENCH_APRON);
    public static final DeferredItem<Item> HARDENED_MANDREL=ITEMS.registerSimpleItem("hardened_mandrel");
    public static final DeferredItem<Item> HARDENED_RACE=ITEMS.registerSimpleItem("hardened_race");
    public static final DeferredBlock<ForgeParts.Face> FORGE_ROPE_DRUM=BLOCKS.registerBlock("forge_rope_drum",ForgeParts.Face::drum,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_ROPE_DRUM_ITEM=ITEMS.registerSimpleBlockItem(FORGE_ROPE_DRUM);
    public static final DeferredBlock<ForgeParts.Face> FORGE_RUNNING_BLOCK=BLOCKS.registerBlock("forge_running_block",ForgeParts.Face::sheave,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_RUNNING_BLOCK_ITEM=ITEMS.registerSimpleBlockItem(FORGE_RUNNING_BLOCK);
    public static final DeferredBlock<ForgeParts.Hoist> FORGE_HOIST=BLOCKS.registerBlock("forge_hoist",ForgeParts.Hoist::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_HOIST_ITEM=ITEMS.registerSimpleBlockItem(FORGE_HOIST);
    public static final DeferredBlock<ForgeParts> FORGE_UPRIGHT=BLOCKS.registerBlock("forge_upright",ForgeParts::upright,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_UPRIGHT_ITEM=ITEMS.registerSimpleBlockItem(FORGE_UPRIGHT);
    public static final DeferredBlock<ForgeParts> FORGE_CROSSBEAM=BLOCKS.registerBlock("forge_crossbeam",ForgeParts::beam,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_CROSSBEAM_ITEM=ITEMS.registerSimpleBlockItem(FORGE_CROSSBEAM);
    public static final DeferredBlock<ForgeParts> HAMMER_TUP=BLOCKS.registerBlock("hammer_tup",ForgeParts::weight,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HAMMER_TUP_ITEM=ITEMS.registerSimpleBlockItem(HAMMER_TUP);
    public static final DeferredBlock<ForgeParts.Face> SWAGE_ANVIL=BLOCKS.registerBlock("swage_anvil",ForgeParts.Face::anvil,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SWAGE_ANVIL_ITEM=ITEMS.registerSimpleBlockItem(SWAGE_ANVIL);
    public static final DeferredBlock<ForgeParts.Face> RING_FULLER=BLOCKS.registerBlock("ring_fuller",ForgeParts.Face::fuller,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RING_FULLER_ITEM=ITEMS.registerSimpleBlockItem(RING_FULLER);
    public static final DeferredBlock<ForgeParts.Face> FORGE_HEARTH=BLOCKS.registerBlock("forge_hearth",ForgeParts.Face::hearth,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORGE_HEARTH_ITEM=ITEMS.registerSimpleBlockItem(FORGE_HEARTH);
    public static final DeferredItem<Item> STEPPED_SHAFT=ITEMS.registerSimpleItem("stepped_shaft");
    public static final DeferredItem<Item> FORGED_RING=ITEMS.registerSimpleItem("forged_ring");
    public static final DeferredBlock<PlateRollBlock.Drive> ROLL_BENDER=BLOCKS.registerBlock("roll_bender",PlateRollBlock.Drive::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROLL_BENDER_ITEM=ITEMS.registerSimpleBlockItem(ROLL_BENDER);
    public static final DeferredBlock<PlateRollBlock.Roll> BENDING_ROLL=BLOCKS.registerBlock("bending_roll",PlateRollBlock.Roll::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BENDING_ROLL_ITEM=ITEMS.registerSimpleBlockItem(BENDING_ROLL);
    public static final DeferredBlock<PlateRollBlock.End> ROLL_CHOCK=BLOCKS.registerBlock("roll_chock",PlateRollBlock.End::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROLL_CHOCK_ITEM=ITEMS.registerSimpleBlockItem(ROLL_CHOCK);
    public static final DeferredBlock<PlateRollBlock.Screw> SCREWDOWN_CHOCK=BLOCKS.registerBlock("screwdown_chock",PlateRollBlock.Screw::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SCREWDOWN_CHOCK_ITEM=ITEMS.registerSimpleBlockItem(SCREWDOWN_CHOCK);
    public static final DeferredBlock<PlateRollBlock.Table> SHEET_FEED_TABLE=BLOCKS.registerBlock("sheet_feed_table",PlateRollBlock.Table::feed,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHEET_FEED_TABLE_ITEM=ITEMS.registerSimpleBlockItem(SHEET_FEED_TABLE);
    public static final DeferredBlock<PlateRollBlock.Table> SHEET_TAKEOFF_TABLE=BLOCKS.registerBlock("sheet_takeoff_table",PlateRollBlock.Table::takeoff,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHEET_TAKEOFF_TABLE_ITEM=ITEMS.registerSimpleBlockItem(SHEET_TAKEOFF_TABLE);
    public static final DeferredItem<Item> ROLLED_STEEL_SLEEVE=ITEMS.registerSimpleItem("rolled_steel_sleeve");
    public static final DeferredItem<Item> CURVED_STEEL_PANEL=ITEMS.registerSimpleItem("curved_steel_panel");
    public static final DeferredBlock<SteamTrainBlock> TRAIN_COOLER=BLOCKS.registerBlock("train_cooler",SteamTrainBlock::coolingBank,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_COOLER_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_COOLER);
    public static final DeferredBlock<SteamTrainBlock.ReturnTap> TRAIN_RETURN_TAP=BLOCKS.registerBlock("train_return_tap",SteamTrainBlock.ReturnTap::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_RETURN_TAP_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_RETURN_TAP);
    public static final DeferredBlock<SteamTrainBlock.FieldEnd> TRAIN_FIELD_END=BLOCKS.registerBlock("train_field_end",SteamTrainBlock.FieldEnd::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_FIELD_END_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_FIELD_END);
    public static final DeferredBlock<SteamTrainBlock.Generator> TRAIN_ALTERNATOR=BLOCKS.registerBlock("train_alternator",SteamTrainBlock.Generator::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_ALTERNATOR_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_ALTERNATOR);
    public static final DeferredBlock<SteamTrainBlock.Axial> TRAIN_THRUST_BEARING=BLOCKS.registerBlock("train_thrust_bearing",SteamTrainBlock.Axial::bearing,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_THRUST_BEARING_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_THRUST_BEARING);
    public static final DeferredBlock<SteamTrainBlock.Axial> TRAIN_IMPULSE_WHEEL=BLOCKS.registerBlock("train_impulse_wheel",SteamTrainBlock.Axial::impulse,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_IMPULSE_WHEEL_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_IMPULSE_WHEEL);
    public static final DeferredBlock<SteamTrainBlock.Diffuser> TRAIN_DIFFUSER=BLOCKS.registerBlock("train_diffuser",SteamTrainBlock.Axial::diffuser,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_DIFFUSER_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_DIFFUSER);
    public static final DeferredBlock<SteamTrainBlock.Axial> TRAIN_EXPANSION_WHEEL=BLOCKS.registerBlock("train_expansion_wheel",SteamTrainBlock.Axial::reaction,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_EXPANSION_WHEEL_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_EXPANSION_WHEEL);
    public static final DeferredBlock<SteamTrainBlock> TRAIN_STEAM_CHEST=BLOCKS.registerBlock("train_steam_chest",SteamTrainBlock::chest,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_STEAM_CHEST_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_STEAM_CHEST);
    public static final DeferredBlock<SteamTrainBlock.Port> TRAIN_INLET=BLOCKS.registerBlock("train_inlet",SteamTrainBlock.Port::inlet,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_INLET_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_INLET);
    public static final DeferredBlock<SteamTrainBlock.Port> TRAIN_EXHAUST=BLOCKS.registerBlock("train_exhaust",SteamTrainBlock.Port::exhaust,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAIN_EXHAUST_ITEM=ITEMS.registerSimpleBlockItem(TRAIN_EXHAUST);
    public static final DeferredBlock<EngineHouseBlock.Bed> ENGINE_MAIN_BEARING=BLOCKS.registerBlock("engine_main_bearing",EngineHouseBlock.Bed::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ENGINE_MAIN_BEARING_ITEM=ITEMS.registerSimpleBlockItem(ENGINE_MAIN_BEARING);
    public static final DeferredBlock<EngineHouseBlock.Crank> ENGINE_CRANK_THROW=BLOCKS.registerBlock("engine_crank_throw",EngineHouseBlock.Crank::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ENGINE_CRANK_THROW_ITEM=ITEMS.registerSimpleBlockItem(ENGINE_CRANK_THROW);
    public static final DeferredBlock<EngineHouseBlock.Axial> CROSSHEAD_GUIDE=BLOCKS.registerBlock("crosshead_guide",EngineHouseBlock.Axial::guide,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CROSSHEAD_GUIDE_ITEM=ITEMS.registerSimpleBlockItem(CROSSHEAD_GUIDE);
    public static final DeferredBlock<EnginePumpBlock> CROSSHEAD_PUMP=BLOCKS.registerBlock("crosshead_pump",EnginePumpBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CROSSHEAD_PUMP_ITEM=ITEMS.registerSimpleBlockItem(CROSSHEAD_PUMP);
    public static final DeferredBlock<EngineHouseBlock.Fitting> POWER_CYLINDER=BLOCKS.registerBlock("power_cylinder",EngineHouseBlock.Fitting::cylinder,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> POWER_CYLINDER_ITEM=ITEMS.registerSimpleBlockItem(POWER_CYLINDER);
    public static final DeferredBlock<EngineHouseBlock.Fitting> ENGINE_STEAM_CHEST=BLOCKS.registerBlock("engine_steam_chest",EngineHouseBlock.Fitting::valve,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ENGINE_STEAM_CHEST_ITEM=ITEMS.registerSimpleBlockItem(ENGINE_STEAM_CHEST);
    public static final DeferredBlock<EngineHouseBlock.Fitting> ENGINE_EXHAUST_HOOD=BLOCKS.registerBlock("engine_exhaust_hood",EngineHouseBlock.Fitting::exhaust,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ENGINE_EXHAUST_HOOD_ITEM=ITEMS.registerSimpleBlockItem(ENGINE_EXHAUST_HOOD);
    public static final DeferredBlock<EngineHouseBlock.Fitting> ENGINE_OUTPUT_BEARING=BLOCKS.registerBlock("engine_output_bearing",EngineHouseBlock.Fitting::output,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ENGINE_OUTPUT_BEARING_ITEM=ITEMS.registerSimpleBlockItem(ENGINE_OUTPUT_BEARING);
    public static final DeferredBlock<PneumaticBlock.Header> AIR_MANIFOLD=BLOCKS.registerBlock("air_manifold",PneumaticBlock.Header::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AIR_MANIFOLD_ITEM=ITEMS.registerSimpleBlockItem(AIR_MANIFOLD);
    public static final DeferredBlock<PressureVessel.Plate> PRESSURE_SHELL=BLOCKS.registerBlock("pressure_shell",PressureVessel.Plate::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PRESSURE_SHELL_ITEM=ITEMS.registerSimpleBlockItem(PRESSURE_SHELL);
    public static final DeferredBlock<PressureVessel.Manway> PRESSURE_MANWAY=BLOCKS.registerBlock("pressure_manway",PressureVessel.Manway::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PRESSURE_MANWAY_ITEM=ITEMS.registerSimpleBlockItem(PRESSURE_MANWAY);
    public static final DeferredBlock<PneumaticBlock.Receiver> AIR_RECEIVER=BLOCKS.registerBlock("air_receiver",PneumaticBlock.Receiver::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AIR_RECEIVER_ITEM=ITEMS.registerSimpleBlockItem(AIR_RECEIVER);
    public static final DeferredBlock<PneumaticBlock.Port> PISTON_COMPRESSOR=BLOCKS.registerBlock("piston_compressor",PneumaticBlock.Port::compressor,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PISTON_COMPRESSOR_ITEM=ITEMS.registerSimpleBlockItem(PISTON_COMPRESSOR);
    public static final DeferredBlock<PneumaticBlock.Port> AIR_EXPANDER=BLOCKS.registerBlock("air_expander",PneumaticBlock.Port::motor,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AIR_EXPANDER_ITEM=ITEMS.registerSimpleBlockItem(AIR_EXPANDER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.AirPriorityValve> AIR_PRIORITY_VALVE=BLOCKS.registerBlock("air_priority_valve",io.github.tki_sor.veilmatics.server.AirPriorityValve::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AIR_PRIORITY_VALVE_ITEM=ITEMS.registerSimpleBlockItem(AIR_PRIORITY_VALVE);
    public static final DeferredBlock<PneumaticBlock.Dock> AIR_BOTTLE_DOCK=BLOCKS.registerBlock("air_bottle_dock",PneumaticBlock.Dock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AIR_BOTTLE_DOCK_ITEM=ITEMS.registerSimpleBlockItem(AIR_BOTTLE_DOCK);
    public static final DeferredBlock<GearCaseBlock.Inlet> GEARBOX_INLET=BLOCKS.registerBlock("gearbox_inlet",GearCaseBlock.Inlet::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEARBOX_INLET_ITEM=ITEMS.registerSimpleBlockItem(GEARBOX_INLET);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.GearShiftBlock> GEARBOX_SELECTOR=BLOCKS.registerBlock("gearbox_selector",io.github.tki_sor.veilmatics.server.GearShiftBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEARBOX_SELECTOR_ITEM=ITEMS.registerSimpleBlockItem(GEARBOX_SELECTOR);
    public static final DeferredBlock<GearCaseBlock> LINE_PULLEY=BLOCKS.registerBlock("line_pulley",GearCaseBlock::sheave,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LINE_PULLEY_ITEM=ITEMS.registerSimpleBlockItem(LINE_PULLEY);
    public static final DeferredBlock<GearCaseBlock> BELT_TAKE_UP=BLOCKS.registerBlock("belt_take_up",GearCaseBlock::takeup,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BELT_TAKE_UP_ITEM=ITEMS.registerSimpleBlockItem(BELT_TAKE_UP);
    public static final DeferredBlock<GearCaseBlock.Port> GEARBOX_TAKEOFF=BLOCKS.registerBlock("gearbox_takeoff",GearCaseBlock.Port::output,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEARBOX_TAKEOFF_ITEM=ITEMS.registerSimpleBlockItem(GEARBOX_TAKEOFF);
    public static final DeferredBlock<GearCaseBlock> PINION_WHEEL=BLOCKS.registerBlock("pinion_wheel",GearCaseBlock::pinion,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PINION_WHEEL_ITEM=ITEMS.registerSimpleBlockItem(PINION_WHEEL);
    public static final DeferredBlock<GearCaseBlock> BULL_WHEEL=BLOCKS.registerBlock("bull_wheel",GearCaseBlock::wheel,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BULL_WHEEL_ITEM=ITEMS.registerSimpleBlockItem(BULL_WHEEL);
    public static final DeferredBlock<GearCaseBlock> LINE_SHAFT_POST=BLOCKS.registerBlock("line_shaft_post",GearCaseBlock::post,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LINE_SHAFT_POST_ITEM=ITEMS.registerSimpleBlockItem(LINE_SHAFT_POST);
    public static final DeferredBlock<InertiaBlock.Spindle> INERTIA_SPINDLE=BLOCKS.registerBlock("inertia_spindle",InertiaBlock.Spindle::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INERTIA_SPINDLE_ITEM=ITEMS.registerSimpleBlockItem(INERTIA_SPINDLE);
    public static final DeferredBlock<InertiaBlock> FLYWHEEL_AXLE=BLOCKS.registerBlock("flywheel_axle",InertiaBlock::axle,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLYWHEEL_AXLE_ITEM=ITEMS.registerSimpleBlockItem(FLYWHEEL_AXLE);
    public static final DeferredBlock<InertiaBlock> FLYWHEEL_SPOKE=BLOCKS.registerBlock("flywheel_spoke",InertiaBlock::spoke,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLYWHEEL_SPOKE_ITEM=ITEMS.registerSimpleBlockItem(FLYWHEEL_SPOKE);
    public static final DeferredBlock<InertiaBlock> FLYWHEEL_RIM=BLOCKS.registerBlock("flywheel_rim",InertiaBlock::rim,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLYWHEEL_RIM_ITEM=ITEMS.registerSimpleBlockItem(FLYWHEEL_RIM);
    public static final DeferredBlock<InertiaBlock.Clutch> FLYWHEEL_CLUTCH=BLOCKS.registerBlock("flywheel_clutch",InertiaBlock.Clutch::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLYWHEEL_CLUTCH_ITEM=ITEMS.registerSimpleBlockItem(FLYWHEEL_CLUTCH);
    public static final DeferredBlock<SailBearingBlock> SAIL_BEARING=BLOCKS.registerBlock("sail_bearing",SailBearingBlock::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SAIL_BEARING_ITEM=ITEMS.registerSimpleBlockItem(SAIL_BEARING);
    public static final DeferredBlock<WindSailBlock> CANVAS_VANE=BLOCKS.registerBlock("canvas_vane",p -> new WindSailBlock(p,false),p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CANVAS_VANE_ITEM=ITEMS.registerSimpleBlockItem(CANVAS_VANE);
    public static final DeferredBlock<WindSailBlock> COPPER_VANE=BLOCKS.registerBlock("copper_vane",p -> new WindSailBlock(p,true),p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COPPER_VANE_ITEM=ITEMS.registerSimpleBlockItem(COPPER_VANE);
    public static final DeferredBlock<WindSailBlock> ROTOR_WEIGHT=BLOCKS.registerBlock("rotor_weight",p->new WindSailBlock(p,false,true),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROTOR_WEIGHT_ITEM=ITEMS.registerSimpleBlockItem(ROTOR_WEIGHT);
    public static final DeferredBlock<WindFootBlock> WIND_FOOT = BLOCKS.registerBlock("wind_foot", WindFootBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WIND_FOOT_ITEM = ITEMS.registerSimpleBlockItem(WIND_FOOT);
    public static final DeferredBlock<RotorTakeoffBlock> ROTOR_TAKEOFF = BLOCKS.registerBlock("rotor_takeoff", RotorTakeoffBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROTOR_TAKEOFF_ITEM = ITEMS.registerSimpleBlockItem(ROTOR_TAKEOFF);
    public static final DeferredBlock<FieldCoilBlock> FIELD_COIL = BLOCKS.registerBlock("field_coil", FieldCoilBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FIELD_COIL_ITEM = ITEMS.registerSimpleBlockItem(FIELD_COIL);
    public static final DeferredBlock<StripPayoffBlock> STRIP_PAYOFF = BLOCKS.registerBlock(
            "strip_payoff", StripPayoffBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STRIP_PAYOFF_ITEM = ITEMS.registerSimpleBlockItem(STRIP_PAYOFF);
    public static final DeferredBlock<WindingHeadBlock> WINDING_HEAD = BLOCKS.registerBlock(
            "winding_head", WindingHeadBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.WindingCharge>> WINDING_CHARGE =
            ENTITIES.register("winding_charge",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.WindingCharge::new,WINDING_HEAD.get()));
    public static final DeferredItem<BlockItem> WINDING_HEAD_ITEM = ITEMS.registerSimpleBlockItem(WINDING_HEAD);

    public static final DeferredBlock<FormingDieBlock> FORMING_DIE = BLOCKS.registerBlock(
            "forming_die", FormingDieBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORMING_DIE_ITEM = ITEMS.registerSimpleBlockItem(FORMING_DIE);
    public static final DeferredBlock<SwageBlock> SWAGE_MILL = BLOCKS.registerBlock(
            "swage_mill", SwageBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SWAGE_MILL_ITEM = ITEMS.registerSimpleBlockItem(SWAGE_MILL);

    public static final DeferredBlock<CharcoalKilnBlock> CHARCOAL_KILN = BLOCKS.registerBlock(
            "charcoal_kiln", CharcoalKilnBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CHARCOAL_KILN_ITEM = ITEMS.registerSimpleBlockItem(CHARCOAL_KILN);
    public static final DeferredBlock<KilnChamberBlock> KILN_CHAMBER = BLOCKS.registerBlock(
            "kiln_chamber", KilnChamberBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_CHAMBER_ITEM = ITEMS.registerSimpleBlockItem(KILN_CHAMBER);
    public static final DeferredBlock<GravityWash> WASH_HEADWORKS = BLOCKS.registerBlock(
            "wash_headworks", GravityWash::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WASH_HEADWORKS_ITEM = ITEMS.registerSimpleBlockItem(WASH_HEADWORKS);
    public static final DeferredBlock<VoxelPlantBlock> WASH_FLUME = BLOCKS.registerBlock(
            "wash_flume", GravityWash::channel, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WASH_FLUME_ITEM = ITEMS.registerSimpleBlockItem(WASH_FLUME);
    public static final DeferredBlock<GravityWash.Deck> GRAVITY_SCREEN = BLOCKS.registerBlock(
            "gravity_screen", GravityWash.Screen::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GRAVITY_SCREEN_ITEM = ITEMS.registerSimpleBlockItem(GRAVITY_SCREEN);
    public static final DeferredBlock<GravityWash.Deck> MAGNETIC_DRUM = BLOCKS.registerBlock(
            "magnetic_drum", p -> new GravityWash.Deck(p,true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MAGNETIC_DRUM_ITEM = ITEMS.registerSimpleBlockItem(MAGNETIC_DRUM);
    public static final DeferredBlock<MineDrifts.Gallery> MINE_GALLERY=BLOCKS.registerBlock("mine_gallery",MineDrifts.Gallery::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MINE_GALLERY_ITEM=ITEMS.registerSimpleBlockItem(MINE_GALLERY);
    public static final DeferredBlock<MineDrifts.Drawbell> ORE_DRAWBELL=BLOCKS.registerBlock("ore_drawbell",MineDrifts.Drawbell::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ORE_DRAWBELL_ITEM=ITEMS.registerSimpleBlockItem(ORE_DRAWBELL);
    public static final DeferredBlock<YardCascade> STOCKYARD_SPILLWAY=BLOCKS.registerBlock("stockyard_spillway",YardCascade::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_SPILLWAY_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_SPILLWAY);
    public static final DeferredBlock<YardReclaimGallery> STOCKYARD_DRAW_GRATE=BLOCKS.registerBlock("stockyard_draw_grate",YardReclaimGallery::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_DRAW_GRATE_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_DRAW_GRATE);
    public static final DeferredBlock<YardStackway> STOCKYARD_STACKWAY=BLOCKS.registerBlock("stockyard_stackway",YardStackway::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_STACKWAY_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_STACKWAY);
    public static final DeferredBlock<YardStackway.Spout> STOCKYARD_TRIPPER=BLOCKS.registerBlock("stockyard_tripper",YardStackway.Spout::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_TRIPPER_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_TRIPPER);
    public static final DeferredBlock<Stockyard.Stacker> AGGREGATE_STACKER=BLOCKS.registerBlock("aggregate_stacker",Stockyard.Stacker::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AGGREGATE_STACKER_ITEM=ITEMS.registerSimpleBlockItem(AGGREGATE_STACKER);
    public static final DeferredBlock<Stockyard.Apron> STOCKYARD_APRON=BLOCKS.registerBlock("stockyard_apron",Stockyard.Apron::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_APRON_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_APRON);
    public static final DeferredBlock<Stockyard.Revetment> STOCKYARD_REVETMENT=BLOCKS.registerBlock("stockyard_revetment",Stockyard.Revetment::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STOCKYARD_REVETMENT_ITEM=ITEMS.registerSimpleBlockItem(STOCKYARD_REVETMENT);
    public static final DeferredBlock<Stockyard.Port> TOE_RECLAIMER=BLOCKS.registerBlock("toe_reclaimer",Stockyard.Port::toe,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TOE_RECLAIMER_ITEM=ITEMS.registerSimpleBlockItem(TOE_RECLAIMER);
    public static final DeferredBlock<Stockyard.Heap> AGGREGATE_HEAP=BLOCKS.registerBlock("aggregate_heap",Stockyard.Heap::new,p->p.strength(.45f).noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE));
    public static final DeferredBlock<WireQuarry> WIRE_SAW_DRIVE=BLOCKS.registerBlock("wire_saw_drive",WireQuarry::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WIRE_SAW_DRIVE_ITEM=ITEMS.registerSimpleBlockItem(WIRE_SAW_DRIVE);
    public static final DeferredBlock<WireQuarry.Sheave> QUARRY_SHEAVE=BLOCKS.registerBlock("quarry_sheave",WireQuarry.Sheave::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_SHEAVE_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_SHEAVE);
    public static final DeferredBlock<WireQuarry.Slide> QUARRY_SLIDE=BLOCKS.registerBlock("quarry_slide",WireQuarry.Slide::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_SLIDE_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_SLIDE);
    public static final DeferredBlock<QuarryScraper> QUARRY_SCRAPER_DOCK=BLOCKS.registerBlock("quarry_scraper_dock",QuarryScraper::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_SCRAPER_DOCK_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_SCRAPER_DOCK);
    public static final DeferredBlock<QuarryPaving> QUARRY_PAVING_RACK=BLOCKS.registerBlock("quarry_paving_rack",QuarryPaving::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_PAVING_RACK_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_PAVING_RACK);
    public static final DeferredBlock<QuarryGradePost> QUARRY_GRADE_POST=BLOCKS.registerBlock("quarry_grade_post",QuarryGradePost::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_GRADE_POST_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_GRADE_POST);
    public static final DeferredBlock<QuarrySpreader> QUARRY_BACKFILL_CHUTE=BLOCKS.registerBlock("quarry_backfill_chute",QuarrySpreader::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_BACKFILL_CHUTE_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_BACKFILL_CHUTE);
    public static final DeferredBlock<QuarryCoolant> QUARRY_WATER_BOX=BLOCKS.registerBlock("quarry_water_box",QuarryCoolant::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_WATER_BOX_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_WATER_BOX);
    public static final DeferredBlock<DressingBridge.Runway> SAW_RUNWAY=BLOCKS.registerBlock("saw_runway",DressingBridge.Runway::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SAW_RUNWAY_ITEM=ITEMS.registerSimpleBlockItem(SAW_RUNWAY);
    public static final DeferredBlock<DressingBridge.Drive> TRAVELLING_SAW=BLOCKS.registerBlock("travelling_saw",DressingBridge.Drive::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TRAVELLING_SAW_ITEM=ITEMS.registerSimpleBlockItem(TRAVELLING_SAW);
    public static final DeferredBlock<DressingMill> DRESSING_MOTOR=BLOCKS.registerBlock("dressing_motor",DressingMill::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DRESSING_MOTOR_ITEM=ITEMS.registerSimpleBlockItem(DRESSING_MOTOR);
    public static final DeferredBlock<DressingMill.Bed> DRESSING_BED=BLOCKS.registerBlock("dressing_bed",DressingMill.Bed::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DRESSING_BED_ITEM=ITEMS.registerSimpleBlockItem(DRESSING_BED);
    public static final DeferredBlock<DressingMill.Part> DRESSING_SAW=BLOCKS.registerBlock("dressing_saw",p->new DressingMill.Part(p,DressingMill.TOOL),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DRESSING_SAW_ITEM=ITEMS.registerSimpleBlockItem(DRESSING_SAW);
    public static final DeferredBlock<WireQuarry.CrossSlide> QUARRY_CROSS_SLIDE=BLOCKS.registerBlock("quarry_cross_slide",WireQuarry.CrossSlide::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> QUARRY_CROSS_SLIDE_ITEM=ITEMS.registerSimpleBlockItem(QUARRY_CROSS_SLIDE);
    public static final DeferredBlock<KilnDryingRack> KILN_DRYING_RACK=BLOCKS.registerBlock("kiln_drying_rack",KilnDryingRack::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_DRYING_RACK_ITEM=ITEMS.registerSimpleBlockItem(KILN_DRYING_RACK);
    public static final DeferredBlock<PaperMill.Wire> FORMING_WIRE=BLOCKS.registerBlock("forming_wire",PaperMill.Wire::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FORMING_WIRE_ITEM=ITEMS.registerSimpleBlockItem(FORMING_WIRE);
    public static final DeferredBlock<PaperMill.Roll> COUCH_ROLL=BLOCKS.registerBlock("couch_roll",PaperMill.Roll::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COUCH_ROLL_ITEM=ITEMS.registerSimpleBlockItem(COUCH_ROLL);
    public static final DeferredBlock<ClayWorks.Washer> CLAY_WASHER = BLOCKS.registerBlock("clay_washer",ClayWorks.Washer::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CLAY_WASHER_ITEM=ITEMS.registerSimpleBlockItem(CLAY_WASHER);
    public static final DeferredBlock<ClayWorks.Bed> SETTLING_BED = BLOCKS.registerBlock("settling_bed",ClayWorks.Bed::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SETTLING_BED_ITEM=ITEMS.registerSimpleBlockItem(SETTLING_BED);
    public static final DeferredBlock<ClayWorks.Platen> FILTER_PLATEN = BLOCKS.registerBlock("filter_platen",ClayWorks.Platen::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FILTER_PLATEN_ITEM=ITEMS.registerSimpleBlockItem(FILTER_PLATEN);
    public static final DeferredBlock<ClayWorks.Cutter> CLAY_CUTTER = BLOCKS.registerBlock("clay_cutter",ClayWorks.Cutter::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CLAY_CUTTER_ITEM=ITEMS.registerSimpleBlockItem(CLAY_CUTTER);
    public static final DeferredBlock<KilnRecuperator> KILN_RECUPERATOR=BLOCKS.registerBlock("kiln_recuperator",KilnRecuperator::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_RECUPERATOR_ITEM=ITEMS.registerSimpleBlockItem(KILN_RECUPERATOR);
    public static final DeferredBlock<FiringTower> CALCINING_FIREBOX=BLOCKS.registerBlock("calcining_firebox",FiringTower::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CALCINING_FIREBOX_ITEM=ITEMS.registerSimpleBlockItem(CALCINING_FIREBOX);
    public static final DeferredBlock<FiringTower.Port> KILN_DRAW_ARCH=BLOCKS.registerBlock("kiln_draw_arch",p->new FiringTower.Port(p,FiringTower.DRAW),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_DRAW_ARCH_ITEM=ITEMS.registerSimpleBlockItem(KILN_DRAW_ARCH);
    public static final DeferredBlock<FiringTower.Port> KILN_CHARGE_BELL=BLOCKS.registerBlock("kiln_charge_bell",p->new FiringTower.Port(p,FiringTower.BELL),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_CHARGE_BELL_ITEM=ITEMS.registerSimpleBlockItem(KILN_CHARGE_BELL);
    public static final DeferredBlock<FiringTower.Course> FIRING_COURSE=BLOCKS.registerBlock("firing_course",FiringTower.Course::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FIRING_COURSE_ITEM=ITEMS.registerSimpleBlockItem(FIRING_COURSE);
    public static final DeferredBlock<FiringTower.Flue> KILN_CROSSFLUE=BLOCKS.registerBlock("kiln_crossflue",FiringTower.Flue::make,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KILN_CROSSFLUE_ITEM=ITEMS.registerSimpleBlockItem(KILN_CROSSFLUE);
    public static final DeferredBlock<GeothermalWell> GEOTHERMAL_WELLHEAD=BLOCKS.registerBlock("geothermal_wellhead",GeothermalWell::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEOTHERMAL_WELLHEAD_ITEM=ITEMS.registerSimpleBlockItem(GEOTHERMAL_WELLHEAD);
    public static final DeferredBlock<GeothermalWell.Member> GEOTHERMAL_CASING=BLOCKS.registerBlock("geothermal_casing",s->new GeothermalWell.Member(s,GeothermalWell.TUBE),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEOTHERMAL_CASING_ITEM=ITEMS.registerSimpleBlockItem(GEOTHERMAL_CASING);
    public static final DeferredBlock<GeothermalWell.Member> BORE_EXCHANGER=BLOCKS.registerBlock("bore_exchanger",s->new GeothermalWell.Member(s,GeothermalWell.ROCK),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BORE_EXCHANGER_ITEM=ITEMS.registerSimpleBlockItem(BORE_EXCHANGER);
    public static final DeferredBlock<GeothermalWell.Valve> WELL_STEAM_VALVE=BLOCKS.registerBlock("well_steam_valve",GeothermalWell.Valve::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WELL_STEAM_VALVE_ITEM=ITEMS.registerSimpleBlockItem(WELL_STEAM_VALVE);
    public static final DeferredBlock<GangueScreen> GANGUE_SCREEN=BLOCKS.registerBlock("gangue_screen",GangueScreen::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GANGUE_SCREEN_ITEM=ITEMS.registerSimpleBlockItem(GANGUE_SCREEN);
    public static final DeferredBlock<SeismicArray> SEISMIC_RECORDER=BLOCKS.registerBlock("seismic_recorder",SeismicArray::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SEISMIC_RECORDER_ITEM=ITEMS.registerSimpleBlockItem(SEISMIC_RECORDER);
    public static final DeferredBlock<SeismicArray.Hammer> DROP_HAMMER=BLOCKS.registerBlock("drop_hammer",SeismicArray.Hammer::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DROP_HAMMER_ITEM=ITEMS.registerSimpleBlockItem(DROP_HAMMER);
    public static final DeferredBlock<SeismicArray.Pickup> GEOPHONE=BLOCKS.registerBlock("geophone",SeismicArray.Pickup::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GEOPHONE_ITEM=ITEMS.registerSimpleBlockItem(GEOPHONE);
    public static final DeferredBlock<PitBackhaul> COUNTERCAGE_DOCK=BLOCKS.registerBlock("countercage_dock",PitBackhaul::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COUNTERCAGE_DOCK_ITEM=ITEMS.registerSimpleBlockItem(COUNTERCAGE_DOCK);
    public static final DeferredBlock<PitCapstan> PIT_CAPSTAN = BLOCKS.registerBlock("pit_capstan",PitCapstan::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PIT_CAPSTAN_ITEM=ITEMS.registerSimpleBlockItem(PIT_CAPSTAN);
    public static final DeferredBlock<PitWorks> PIT_WINDER = BLOCKS.registerBlock(
            "pit_winder", PitWorks::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PIT_WINDER_ITEM = ITEMS.registerSimpleBlockItem(PIT_WINDER);
    public static final DeferredBlock<PitWorks.Collar> SHAFT_COLLAR = BLOCKS.registerBlock(
            "shaft_collar", PitWorks.Collar::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHAFT_COLLAR_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_COLLAR);
    public static final DeferredBlock<VoxelPlantBlock> SKIP_GUIDE = BLOCKS.registerBlock(
            "skip_guide", PitWorks::guide, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SKIP_GUIDE_ITEM = ITEMS.registerSimpleBlockItem(SKIP_GUIDE);
    public static final DeferredBlock<PitWorks.Sheave> HEAD_SHEAVE = BLOCKS.registerBlock(
            "head_sheave", PitWorks.Sheave::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEAD_SHEAVE_ITEM = ITEMS.registerSimpleBlockItem(HEAD_SHEAVE);
    public static final DeferredBlock<PitWorks.Tippler> ORE_TIPPLER = BLOCKS.registerBlock(
            "ore_tippler", PitWorks.Tippler::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ORE_TIPPLER_ITEM = ITEMS.registerSimpleBlockItem(ORE_TIPPLER);
    public static final DeferredBlock<InductionHearth> INDUCTION_HEARTH = BLOCKS.registerBlock(
            "induction_hearth", InductionHearth::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INDUCTION_HEARTH_ITEM = ITEMS.registerSimpleBlockItem(INDUCTION_HEARTH);
    public static final DeferredBlock<VoxelPlantBlock> MELT_CRUCIBLE = BLOCKS.registerBlock(
            "melt_crucible", io.github.tki_sor.veilmatics.server.OpenCrucible::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MELT_CRUCIBLE_ITEM = ITEMS.registerSimpleBlockItem(MELT_CRUCIBLE);
    public static final DeferredBlock<InductionHearth.Winding> HEARTH_WINDING = BLOCKS.registerBlock(
            "hearth_winding", InductionHearth.Winding::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HEARTH_WINDING_ITEM = ITEMS.registerSimpleBlockItem(HEARTH_WINDING);
    public static final DeferredBlock<VoxelPlantBlock> CHARGE_HATCH = BLOCKS.registerBlock(
            "charge_hatch", p -> new InductionHearth.Mouth(p,true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CHARGE_HATCH_ITEM = ITEMS.registerSimpleBlockItem(CHARGE_HATCH);
    public static final DeferredBlock<VoxelPlantBlock> CASTING_TAP = BLOCKS.registerBlock(
            "casting_tap", p -> new InductionHearth.Mouth(p,false), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CASTING_TAP_ITEM = ITEMS.registerSimpleBlockItem(CASTING_TAP);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.FoundryTuyere> FOUNDRY_TUYERE = BLOCKS.registerBlock(
            "foundry_tuyere", io.github.tki_sor.veilmatics.server.FoundryTuyere::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FOUNDRY_TUYERE_ITEM = ITEMS.registerSimpleBlockItem(FOUNDRY_TUYERE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.FoundryRegenerator> CHARGE_REGENERATOR=BLOCKS.registerBlock(
            "charge_regenerator",io.github.tki_sor.veilmatics.server.FoundryRegenerator::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CHARGE_REGENERATOR_ITEM=ITEMS.registerSimpleBlockItem(CHARGE_REGENERATOR);
    public static final DeferredBlock<BlastFoundryBlock> BLAST_FOUNDRY = BLOCKS.registerBlock(
            "blast_foundry", BlastFoundryBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BLAST_FOUNDRY_ITEM = ITEMS.registerSimpleBlockItem(BLAST_FOUNDRY);
    public static final DeferredBlock<BlastSectionBlock> BLAST_SECTION = BLOCKS.registerBlock(
            "blast_section", BlastSectionBlock::new, p -> machine(p).noOcclusion()
                    .lightLevel(state -> state.getValue(BlastSectionBlock.LIT) ? 6 : 0));
    public static final DeferredItem<BlockItem> BLAST_SECTION_ITEM = ITEMS.registerSimpleBlockItem(BLAST_SECTION);
    public static final DeferredBlock<BlastStoveBlock> BLAST_STOVE = BLOCKS.registerBlock(
            "blast_stove", BlastStoveBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BLAST_STOVE_ITEM = ITEMS.registerSimpleBlockItem(BLAST_STOVE);
    public static final DeferredBlock<BlastStoveBlock> INDUCTION_COIL = BLOCKS.registerBlock(
            "induction_coil", BlastStoveBlock.Jacket::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INDUCTION_COIL_ITEM = ITEMS.registerSimpleBlockItem(INDUCTION_COIL);
    public static final DeferredItem<Item> CRUSHED_IRON = ITEMS.registerSimpleItem("crushed_iron");
    public static final DeferredItem<Item> CRUSHED_COPPER = ITEMS.registerSimpleItem("crushed_copper");
    public static final DeferredBlock<CrystalPanBlock> CRYSTAL_PAN = BLOCKS.registerBlock(
            "crystal_pan", CrystalPanBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRYSTAL_PAN_ITEM = ITEMS.registerSimpleBlockItem(CRYSTAL_PAN);
    public static final DeferredBlock<HydroHoistBlock> HYDRO_HOIST = BLOCKS.registerBlock(
            "hydro_hoist", HydroHoistBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HYDRO_HOIST_ITEM = ITEMS.registerSimpleBlockItem(HYDRO_HOIST);
    public static final DeferredBlock<HoistFrameBlock> HOIST_FRAME = BLOCKS.registerBlock(
            "hoist_frame", HoistFrameBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HOIST_FRAME_ITEM = ITEMS.registerSimpleBlockItem(HOIST_FRAME);
    public static final DeferredBlock<HoistFrameBlock.Tray> RETURN_TRAY = BLOCKS.registerBlock(
            "return_tray", HoistFrameBlock.Tray::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RETURN_TRAY_ITEM = ITEMS.registerSimpleBlockItem(RETURN_TRAY);
    public static final DeferredBlock<HoistFrameBlock.Balance> HOIST_BALANCE = BLOCKS.registerBlock(
            "hoist_balance", HoistFrameBlock.Balance::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HOIST_BALANCE_ITEM = ITEMS.registerSimpleBlockItem(HOIST_BALANCE);
    public static final DeferredBlock<ContinuousCasterBlock> CONTINUOUS_CASTER = BLOCKS.registerBlock(
            "continuous_caster", ContinuousCasterBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONTINUOUS_CASTER_ITEM = ITEMS.registerSimpleBlockItem(CONTINUOUS_CASTER);
    public static final DeferredBlock<CastingTroughBlock> CASTING_TROUGH = BLOCKS.registerBlock(
            "casting_trough", CastingTroughBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CASTING_TROUGH_ITEM = ITEMS.registerSimpleBlockItem(CASTING_TROUGH);
    public static final DeferredBlock<CastingDiverterBlock> CASTING_DIVERTER = BLOCKS.registerBlock(
            "casting_diverter", CastingDiverterBlock::new, p -> machine(p).noOcclusion().isRedstoneConductor((s, l, pos) -> false));
    public static final DeferredItem<BlockItem> CASTING_DIVERTER_ITEM = ITEMS.registerSimpleBlockItem(CASTING_DIVERTER);
    public static final DeferredBlock<ChillRollBlock> CHILL_ROLL = BLOCKS.registerBlock(
            "chill_roll", ChillRollBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CHILL_ROLL_ITEM = ITEMS.registerSimpleBlockItem(CHILL_ROLL);
    public static final DeferredBlock<CarbonHeadBlock> CARBON_HEAD = BLOCKS.registerBlock(
            "carbon_head", CarbonHeadBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CARBON_HEAD_ITEM = ITEMS.registerSimpleBlockItem(CARBON_HEAD);
    public static final DeferredBlock<SalvageBenchBlock> SALVAGE_BENCH = BLOCKS.registerBlock(
            "salvage_bench", SalvageBenchBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredBlock<GearLatheBlock> GEAR_LATHE = BLOCKS.registerBlock(
            "gear_lathe", GearLatheBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SALVAGE_BENCH_ITEM = ITEMS.registerSimpleBlockItem(SALVAGE_BENCH);
    public static final DeferredItem<BlockItem> GEAR_LATHE_ITEM = ITEMS.registerSimpleBlockItem(GEAR_LATHE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallController> HALL_PRESS_CONTROL=BLOCKS.registerBlock(
            "hall_press_control",io.github.tki_sor.veilmatics.server.PressHallController::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallPart> HALL_PRESS_COLUMN=BLOCKS.registerBlock(
            "hall_press_column",io.github.tki_sor.veilmatics.server.PressHallPart::column,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallPart> HALL_PRESS_BEAM=BLOCKS.registerBlock(
            "hall_press_beam",io.github.tki_sor.veilmatics.server.PressHallPart::beam,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallPart> HALL_PRESS_RAM=BLOCKS.registerBlock(
            "hall_press_ram",io.github.tki_sor.veilmatics.server.PressHallPart::ram,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressBedTransferBlock> HALL_PRESS_INTAKE=BLOCKS.registerBlock(
            "hall_press_intake",io.github.tki_sor.veilmatics.server.PressBedTransferBlock::intake,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressBedTransferBlock> HALL_PRESS_PUSHER=BLOCKS.registerBlock(
            "hall_press_pusher",io.github.tki_sor.veilmatics.server.PressBedTransferBlock::pusher,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressBedTransferBlock> HALL_PRESS_ROLLOUT=BLOCKS.registerBlock(
            "hall_press_rollout",io.github.tki_sor.veilmatics.server.PressBedTransferBlock::roller,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HALL_PRESS_INTAKE_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_INTAKE);
    public static final DeferredItem<BlockItem> HALL_PRESS_PUSHER_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_PUSHER);
    public static final DeferredItem<BlockItem> HALL_PRESS_ROLLOUT_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_ROLLOUT);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.PressBedSeat>> HALL_PRESS_TRANSFER_ENTITY=
            ENTITIES.register("hall_press_transfer",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.PressBedSeat::new,
                    HALL_PRESS_INTAKE.get(),HALL_PRESS_PUSHER.get(),HALL_PRESS_ROLLOUT.get()));
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallBed> HALL_PRESS_BED=BLOCKS.registerBlock(
            "hall_press_bed",io.github.tki_sor.veilmatics.server.PressHallBed::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressHallEccentricBlock> HALL_PRESS_ECCENTRIC=BLOCKS.registerBlock(
            "hall_press_eccentric",io.github.tki_sor.veilmatics.server.PressHallEccentricBlock::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PortalPressLink> PORTAL_PRESS_LINK=BLOCKS.registerBlock(
            "press_crown_link",io.github.tki_sor.veilmatics.server.PortalPressLink::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PORTAL_PRESS_LINK_ITEM=ITEMS.registerSimpleBlockItem(PORTAL_PRESS_LINK);
    public static final DeferredItem<BlockItem> HALL_PRESS_ECCENTRIC_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_ECCENTRIC);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressLiftFitting> HALL_PRESS_LIFT_RAIL=BLOCKS.registerBlock(
            "hall_press_lift_rail",io.github.tki_sor.veilmatics.server.PressLiftFitting::rail,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressLiftFitting.Head> HALL_PRESS_LIFT_HEAD=BLOCKS.registerBlock(
            "hall_press_lift_head",io.github.tki_sor.veilmatics.server.PressLiftFitting.Head::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PressLiftFitting.Dock> HALL_PRESS_LIFT_DOCK=BLOCKS.registerBlock(
            "hall_press_lift_dock",io.github.tki_sor.veilmatics.server.PressLiftFitting.Dock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> HALL_PRESS_LIFT_RAIL_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_LIFT_RAIL);
    public static final DeferredItem<BlockItem> HALL_PRESS_LIFT_HEAD_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_LIFT_HEAD);
    public static final DeferredItem<BlockItem> HALL_PRESS_LIFT_DOCK_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_LIFT_DOCK);
    public static final DeferredItem<BlockItem> HALL_PRESS_CONTROL_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_CONTROL);
    public static final DeferredItem<BlockItem> HALL_PRESS_COLUMN_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_COLUMN);
    public static final DeferredItem<BlockItem> HALL_PRESS_BEAM_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_BEAM);
    public static final DeferredItem<BlockItem> HALL_PRESS_RAM_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_RAM);
    public static final DeferredItem<BlockItem> HALL_PRESS_BED_ITEM=ITEMS.registerSimpleBlockItem(HALL_PRESS_BED);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.PressHallCabinet>> HALL_PRESS_CABINET_ENTITY=
            ENTITIES.register("hall_press_cabinet",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.PressHallCabinet::new,HALL_PRESS_CONTROL.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.PressBayEntity>> HALL_PRESS_BED_ENTITY=
            ENTITIES.register("hall_press_bed",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.PressBayEntity::new,HALL_PRESS_BED.get()));
    public static final DeferredBlock<PrecisionWorksBlock> PRECISION_WORKS=BLOCKS.registerBlock(
            "precision_works",PrecisionWorksBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PRECISION_WORKS_ITEM=ITEMS.registerSimpleBlockItem(PRECISION_WORKS);
    public static final DeferredBlock<PrecisionFixtureBlock> WORKHOLDING_BED=BLOCKS.registerBlock(
            "workholding_bed",PrecisionFixtureBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WORKHOLDING_BED_ITEM=ITEMS.registerSimpleBlockItem(WORKHOLDING_BED);
    public static final DeferredBlock<TraverseWayBlock> TRAVERSE_WAY=BLOCKS.registerBlock(
            "traverse_way",TraverseWayBlock::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.TraverseIndexBlock> TRAVERSE_INDEX=BLOCKS.registerBlock(
            "traverse_index",io.github.tki_sor.veilmatics.server.TraverseIndexBlock::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.SpindleTurnoutBlock> SPINDLE_TURNOUT=BLOCKS.registerBlock(
            "spindle_turnout",io.github.tki_sor.veilmatics.server.SpindleTurnoutBlock::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PortalMillBlock.Datum> PORTAL_HEADSTOCK=BLOCKS.registerBlock(
            "portal_headstock",io.github.tki_sor.veilmatics.server.PortalMillBlock.Datum::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PortalMillBlock.Spar> PORTAL_SPAR=BLOCKS.registerBlock(
            "portal_spar",io.github.tki_sor.veilmatics.server.PortalMillBlock.Spar::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PORTAL_HEADSTOCK_ITEM=ITEMS.registerSimpleBlockItem(PORTAL_HEADSTOCK),PORTAL_SPAR_ITEM=ITEMS.registerSimpleBlockItem(PORTAL_SPAR);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.TurretMountBlock> SPINDLE_TURRET=BLOCKS.registerBlock(
            "spindle_turret",io.github.tki_sor.veilmatics.server.TurretMountBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPINDLE_TURRET_ITEM=ITEMS.registerSimpleBlockItem(SPINDLE_TURRET);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.GantryQuill> QUILL_STAGE=BLOCKS.registerBlock(
            "quill_stage",io.github.tki_sor.veilmatics.server.GantryQuill::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ToolExchange> TOOL_EXCHANGE=BLOCKS.registerBlock(
            "tool_exchange",io.github.tki_sor.veilmatics.server.ToolExchange::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.DrillJig> DRILL_JIG=BLOCKS.registerBlock("drill_jig",io.github.tki_sor.veilmatics.server.DrillJig::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.TurningHeadstock> TURNING_HEADSTOCK=BLOCKS.registerBlock("turning_headstock",io.github.tki_sor.veilmatics.server.TurningHeadstock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TURNING_HEADSTOCK_ITEM=ITEMS.registerSimpleBlockItem(TURNING_HEADSTOCK);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ProfileStopBlock> COPYING_STOP=BLOCKS.registerBlock("copying_stop",io.github.tki_sor.veilmatics.server.ProfileStopBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COPYING_STOP_ITEM=ITEMS.registerSimpleBlockItem(COPYING_STOP);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PlateRollBlock.Roll> BEADED_FORM_ROLL=BLOCKS.registerBlock("beaded_form_roll",p->new io.github.tki_sor.veilmatics.server.PlateRollBlock.Collar(p,1),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BEADED_FORM_ROLL_ITEM=ITEMS.registerSimpleBlockItem(BEADED_FORM_ROLL);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PlateRollBlock.Roll> GROOVED_FORM_ROLL=BLOCKS.registerBlock("grooved_form_roll",p->new io.github.tki_sor.veilmatics.server.PlateRollBlock.Collar(p,2),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GROOVED_FORM_ROLL_ITEM=ITEMS.registerSimpleBlockItem(GROOVED_FORM_ROLL);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.BoringGuideBlock> BORING_BAR_GUIDE=BLOCKS.registerBlock("boring_bar_guide",io.github.tki_sor.veilmatics.server.BoringGuideBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BORING_BAR_GUIDE_ITEM=ITEMS.registerSimpleBlockItem(BORING_BAR_GUIDE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.LiveCenterBlock> TURNING_TAILSTOCK=BLOCKS.registerBlock("turning_tailstock",io.github.tki_sor.veilmatics.server.LiveCenterBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TURNING_TAILSTOCK_ITEM=ITEMS.registerSimpleBlockItem(TURNING_TAILSTOCK);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.IndexBearing> INDEX_BEARING=BLOCKS.registerBlock("index_bearing",io.github.tki_sor.veilmatics.server.IndexBearing::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INDEX_BEARING_ITEM=ITEMS.registerSimpleBlockItem(INDEX_BEARING);
    public static final DeferredItem<BlockItem> DRILL_JIG_ITEM=ITEMS.registerSimpleBlockItem(DRILL_JIG);
    public static final DeferredBlock<PalletChanger> PALLET_CHANGER=BLOCKS.registerBlock("pallet_changer",PalletChanger::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PALLET_CHANGER_ITEM=ITEMS.registerSimpleBlockItem(PALLET_CHANGER);
    public static final DeferredItem<Item> MACHINING_PALLET=ITEMS.registerSimpleItem("machining_pallet");
    public static final DeferredItem<Item> LOADED_BEARING_PALLET=ITEMS.registerSimpleItem("loaded_bearing_pallet");
    public static final DeferredItem<BlockItem> TOOL_EXCHANGE_ITEM=ITEMS.registerSimpleBlockItem(TOOL_EXCHANGE);
    public static final DeferredItem<BlockItem> QUILL_STAGE_ITEM=ITEMS.registerSimpleBlockItem(QUILL_STAGE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.BeamSteadyBlock> BEAM_STEADY=BLOCKS.registerBlock(
            "beam_steady",io.github.tki_sor.veilmatics.server.BeamSteadyBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BEAM_STEADY_ITEM=ITEMS.registerSimpleBlockItem(BEAM_STEADY);
    public static final DeferredBlock<TwinRunwayBlock> TWIN_RUNWAY=BLOCKS.registerBlock(
            "twin_runway",TwinRunwayBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TWIN_RUNWAY_ITEM=ITEMS.registerSimpleBlockItem(TWIN_RUNWAY);
    public static final DeferredItem<BlockItem> SPINDLE_TURNOUT_ITEM=ITEMS.registerSimpleBlockItem(SPINDLE_TURNOUT);
    public static final DeferredItem<BlockItem> TRAVERSE_INDEX_ITEM=ITEMS.registerSimpleBlockItem(TRAVERSE_INDEX);
    public static final DeferredItem<BlockItem> TRAVERSE_WAY_ITEM=ITEMS.registerSimpleBlockItem(TRAVERSE_WAY);
    public static final DeferredBlock<PrecisionFixtureBlock> ROTARY_FIXTURE=BLOCKS.registerBlock(
            "rotary_fixture",p->new PrecisionFixtureBlock(p,true),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROTARY_FIXTURE_ITEM=ITEMS.registerSimpleBlockItem(ROTARY_FIXTURE);
    public static final DeferredBlock<PrecisionFixtureBlock> PIPE_VISE=BLOCKS.registerBlock(
            "pipe_vise",p->new PrecisionFixtureBlock(p,"pipe_vise"),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PIPE_VISE_ITEM=ITEMS.registerSimpleBlockItem(PIPE_VISE);
    public static final DeferredBlock<VoxelPlantBlock> BORING_SLIDE=BLOCKS.registerBlock(
            "boring_slide",p->new VoxelPlantBlock(p,"precision","spindle",false),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BORING_SLIDE_ITEM=ITEMS.registerSimpleBlockItem(BORING_SLIDE);
    public static final DeferredBlock<VoxelPlantBlock> PROFILE_SPINDLE=BLOCKS.registerBlock(
            "profile_spindle",p->new VoxelPlantBlock(p,"precision","profile_spindle",false),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PROFILE_SPINDLE_ITEM=ITEMS.registerSimpleBlockItem(PROFILE_SPINDLE);
    public static final DeferredBlock<MachiningPortBlock> MACHINING_PORT=BLOCKS.registerBlock(
            "machining_port",MachiningPortBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MACHINING_PORT_ITEM=ITEMS.registerSimpleBlockItem(MACHINING_PORT);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.BarFeedCradle> BAR_FEED_CRADLE=BLOCKS.registerBlock("bar_feed_cradle",io.github.tki_sor.veilmatics.server.BarFeedCradle::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.BarDropSlide> BAR_FEED_SLIDE=BLOCKS.registerBlock("bar_feed_slide",io.github.tki_sor.veilmatics.server.BarDropSlide::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BAR_FEED_SLIDE_ITEM=ITEMS.registerSimpleBlockItem(BAR_FEED_SLIDE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.BarTurnRack> BAR_TURN_RACK=BLOCKS.registerBlock("bar_turn_rack",io.github.tki_sor.veilmatics.server.BarTurnRack::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BAR_TURN_RACK_ITEM=ITEMS.registerSimpleBlockItem(BAR_TURN_RACK);
    public static final DeferredItem<BlockItem> BAR_FEED_CRADLE_ITEM=ITEMS.registerSimpleBlockItem(BAR_FEED_CRADLE);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.BarFeedTray>> BAR_FEED_TRAY=ENTITIES.register("bar_feed_cradle",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.BarFeedTray::new,BAR_FEED_CRADLE.get(),BAR_FEED_SLIDE.get(),BAR_TURN_RACK.get()));
    public static final DeferredBlock<PortalLandingBlock> PORTAL_LANDING=BLOCKS.registerBlock(
            "portal_landing",PortalLandingBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PORTAL_LANDING_ITEM=ITEMS.registerSimpleBlockItem(PORTAL_LANDING);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<PortalLandingEntity>> PORTAL_LANDING_ENTITY=
            ENTITIES.register("portal_landing",()->new BlockEntityType<>(PortalLandingEntity::new,PORTAL_LANDING.get()));
    public static final DeferredBlock<MachiningDriveBlock> MACHINING_DRIVE=BLOCKS.registerBlock(
            "machining_drive",MachiningDriveBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MACHINING_DRIVE_ITEM=ITEMS.registerSimpleBlockItem(MACHINING_DRIVE);

    public static final DeferredBlock<IndexingHeadBlock> INDEXING_HEAD = BLOCKS.registerBlock(
            "indexing_head", IndexingHeadBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INDEXING_HEAD_ITEM = ITEMS.registerSimpleBlockItem(INDEXING_HEAD);

    public static final DeferredBlock<CrusherRollBlock> CRUSHER_ROLL = BLOCKS.registerBlock(
            "crusher_roll", CrusherRollBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRUSHER_ROLL_ITEM = ITEMS.registerSimpleBlockItem(CRUSHER_ROLL);
    public static final DeferredBlock<OreCrusherBlock> ORE_CRUSHER = BLOCKS.registerBlock(
            "ore_crusher", OreCrusherBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ORE_CRUSHER_ITEM = ITEMS.registerSimpleBlockItem(ORE_CRUSHER);
    public static final DeferredBlock<TimberMillBlock> TIMBER_MILL = BLOCKS.registerBlock(
            "timber_mill", TimberMillBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TIMBER_MILL_ITEM = ITEMS.registerSimpleBlockItem(TIMBER_MILL);
    public static final DeferredBlock<PulpScreenBlock> PULP_SCREEN = BLOCKS.registerBlock(
            "pulp_screen", PulpScreenBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> PULP_SCREEN_ITEM = ITEMS.registerSimpleBlockItem(PULP_SCREEN);
    public static final DeferredBlock<MagneticSeparatorBlock> MAGNETIC_SEPARATOR = BLOCKS.registerBlock(
            "magnetic_separator", MagneticSeparatorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MAGNETIC_SEPARATOR_ITEM = ITEMS.registerSimpleBlockItem(MAGNETIC_SEPARATOR);
    public static final DeferredBlock<RecoverySluiceBlock> RECOVERY_SLUICE = BLOCKS.registerBlock(
            "recovery_sluice", RecoverySluiceBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RECOVERY_SLUICE_ITEM = ITEMS.registerSimpleBlockItem(RECOVERY_SLUICE);
    public static final DeferredBlock<RiffleBlock> RIFFLE_TABLE = BLOCKS.registerBlock(
            "riffle_table", RiffleBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RIFFLE_TABLE_ITEM = ITEMS.registerSimpleBlockItem(RIFFLE_TABLE);

    public static final DeferredBlock<PoweredMineBlock> POWERED_MINE = BLOCKS.registerBlock(
            "powered_mine", PoweredMineBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> POWERED_MINE_ITEM = ITEMS.registerSimpleBlockItem(POWERED_MINE);

    public static final DeferredBlock<LodeGaugeBlock> LODE_GAUGE = BLOCKS.registerBlock(
            "lode_gauge", LodeGaugeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LODE_GAUGE_ITEM = ITEMS.registerSimpleBlockItem(LODE_GAUGE);

    public static final DeferredBlock<TallyCounterBlock> TALLY_COUNTER = BLOCKS.registerBlock(
            "tally_counter", TallyCounterBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TALLY_COUNTER_ITEM = ITEMS.registerSimpleBlockItem(TALLY_COUNTER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TallyCounterEntity>> TALLY_MOVEMENT =
            ENTITIES.register("tally_movement", () -> new BlockEntityType<>(TallyCounterEntity::new, TALLY_COUNTER.get()));

    public static final DeferredBlock<CapacitorBankBlock> CAPACITOR_BANK = BLOCKS.registerBlock(
            "capacitor_bank", CapacitorBankBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CAPACITOR_BANK_ITEM = ITEMS.registerSimpleBlockItem(CAPACITOR_BANK);
    public static final DeferredBlock<CapacitorTapBlock> CAPACITOR_TAP = BLOCKS.registerBlock(
            "capacitor_tap", CapacitorTapBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CAPACITOR_TAP_ITEM = ITEMS.registerSimpleBlockItem(CAPACITOR_TAP);
    public static final DeferredBlock<PowerAccumulatorBlock> POWER_ACCUMULATOR = BLOCKS.registerBlock(
            "power_accumulator", PowerAccumulatorBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> POWER_ACCUMULATOR_ITEM = ITEMS.registerSimpleBlockItem(POWER_ACCUMULATOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerAccumulatorBlock.OutputClock>>
            ACCUMULATOR_CLOCK = ENTITIES.register("accumulator_clock",
                    () -> new BlockEntityType<>(PowerAccumulatorBlock.OutputClock::new, POWER_ACCUMULATOR.get()));

    public static final DeferredBlock<StockSensorBlock> STOCK_SENSOR = BLOCKS.registerBlock(
            "stock_sensor", StockSensorBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> STOCK_SENSOR_ITEM = ITEMS.registerSimpleBlockItem(STOCK_SENSOR);
    public static final DeferredBlock<StockGateBlock> STOCK_GATE = BLOCKS.registerBlock(
            "stock_gate", StockGateBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> STOCK_GATE_ITEM = ITEMS.registerSimpleBlockItem(STOCK_GATE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StockGateEntity>> STOCK_GATE_ENTITY =
            ENTITIES.register("stock_gate", () -> new BlockEntityType<>(StockGateEntity::new, STOCK_GATE.get()));

    public static final DeferredBlock<MoonCellGeneratorBlock> MOON_CELL_GENERATOR = BLOCKS.registerBlock(
            "moon_cell_generator", MoonCellGeneratorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MOON_CELL_GENERATOR_ITEM = ITEMS.registerSimpleBlockItem(MOON_CELL_GENERATOR);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SiteCaseItem.Contents>> CASE_PARTS =
            COMPONENTS.registerComponentType("case_parts", p -> p.persistent(SiteCaseItem.Contents.CODEC)
                    .networkSynchronized(SiteCaseItem.Contents.STREAM));
    public static final DeferredItem<SiteCaseItem> SITE_CASE =
            ITEMS.registerItem("site_case", SiteCaseItem::new, p -> p.stacksTo(1));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<KitDocketItem.Bill>> EQUIPMENT_BILL =
            COMPONENTS.registerComponentType("equipment_bill", p -> p.persistent(KitDocketItem.Bill.CODEC)
                    .networkSynchronized(KitDocketItem.Bill.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DocketRun>> PRINT_RUN =
            COMPONENTS.registerComponentType("print_run", p -> p.persistent(DocketRun.CODEC)
                    .networkSynchronized(DocketRun.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RUN_PAGE =
            COMPONENTS.registerComponentType("run_page", p -> p.persistent(Codec.intRange(4, 15))
                    .networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final DeferredItem<KitDocketItem> SITE_DOCKET =
            ITEMS.registerItem("site_docket", KitDocketItem::new, p -> p.stacksTo(1));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ParcelItem.Lot>> PARCEL_LOT =
            COMPONENTS.registerComponentType("parcel_lot", p -> p.persistent(ParcelItem.Lot.CODEC)
                    .networkSynchronized(ParcelItem.Lot.STREAM));
    public static final DeferredItem<ParcelItem> PARCEL =
            ITEMS.registerItem("parcel", ParcelItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<PowerProbeItem> POWER_PROBE =
            ITEMS.registerItem("power_probe", PowerProbeItem::new, p -> p.stacksTo(1));

    public static final DeferredBlock<MeteredFeederBlock> METERED_FEEDER = BLOCKS.registerBlock(
            "metered_feeder", MeteredFeederBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> METERED_FEEDER_ITEM = ITEMS.registerSimpleBlockItem(METERED_FEEDER);

    public static final DeferredBlock<ElectricMotorBlock> ELECTRIC_MOTOR = BLOCKS.registerBlock(
            "electric_motor", ElectricMotorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ELECTRIC_MOTOR_ITEM = ITEMS.registerSimpleBlockItem(ELECTRIC_MOTOR);
    public static final DeferredBlock<FlywheelStarterBlock> FLYWHEEL_STARTER = BLOCKS.registerBlock(
            "flywheel_starter", FlywheelStarterBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLYWHEEL_STARTER_ITEM = ITEMS.registerSimpleBlockItem(FLYWHEEL_STARTER);

    public static final DeferredBlock<AmethystCollectorBlock> AMETHYST_COLLECTOR = BLOCKS.registerBlock(
            "amethyst_collector", AmethystCollectorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AMETHYST_COLLECTOR_ITEM = ITEMS.registerSimpleBlockItem(AMETHYST_COLLECTOR);

    public static final DeferredBlock<RefluxStillBlock> REFLUX_STILL = BLOCKS.registerBlock(
            "reflux_still", RefluxStillBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> REFLUX_STILL_ITEM = ITEMS.registerSimpleBlockItem(REFLUX_STILL);
    public static final DeferredBlock<WashGalleryBlock> WASH_GALLERY = BLOCKS.registerBlock(
            "wash_gallery", WashGalleryBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> WASH_GALLERY_ITEM = ITEMS.registerSimpleBlockItem(WASH_GALLERY);
    public static final DeferredBlock<RelayPumpBlock> RELAY_PUMP = BLOCKS.registerBlock(
            "relay_pump", RelayPumpBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> RELAY_PUMP_ITEM = ITEMS.registerSimpleBlockItem(RELAY_PUMP);
    public static final DeferredBlock<HeadRunnerBlock> HEAD_RUNNER = BLOCKS.registerBlock(
            "head_runner", HeadRunnerBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> HEAD_RUNNER_ITEM = ITEMS.registerSimpleBlockItem(HEAD_RUNNER);
    public static final DeferredBlock<WeirBlock> SPILL_WEIR = BLOCKS.registerBlock(
            "spill_weir", WeirBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> SPILL_WEIR_ITEM = ITEMS.registerSimpleBlockItem(SPILL_WEIR);
    public static final DeferredBlock<PenstockBlock> PENSTOCK = BLOCKS.registerBlock(
            "penstock", PenstockBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> PENSTOCK_ITEM = ITEMS.registerSimpleBlockItem(PENSTOCK);

    public static final DeferredBlock<RiverPumpBlock> RIVER_PUMP = BLOCKS.registerBlock(
            "river_pump", RiverPumpBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RIVER_PUMP_ITEM = ITEMS.registerSimpleBlockItem(RIVER_PUMP);

    public static final DeferredBlock<SteamDuctBlock> STEAM_DUCT = BLOCKS.registerBlock(
            "steam_duct", SteamDuctBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_DUCT_ITEM = ITEMS.registerSimpleBlockItem(STEAM_DUCT);

    public static final DeferredBlock<SteamEngineBlock> STEAM_ENGINE = BLOCKS.registerBlock(
            "steam_engine", SteamEngineBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_ENGINE_ITEM = ITEMS.registerSimpleBlockItem(STEAM_ENGINE);
    public static final DeferredBlock<SteamDrumBlock> STEAM_DRUM = BLOCKS.registerBlock(
            "steam_drum", SteamDrumBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_DRUM_ITEM = ITEMS.registerSimpleBlockItem(STEAM_DRUM);
    public static final DeferredBlock<ImpulseTurbineBlock> IMPULSE_TURBINE = BLOCKS.registerBlock(
            "impulse_turbine", ImpulseTurbineBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> IMPULSE_TURBINE_ITEM = ITEMS.registerSimpleBlockItem(IMPULSE_TURBINE);
    public static final DeferredBlock<ReturnCasingBlock> RETURN_CASING = BLOCKS.registerBlock(
            "return_casing", ReturnCasingBlock::new, p -> machine(p).noOcclusion().dynamicShape());
    public static final DeferredItem<BlockItem> RETURN_CASING_ITEM = ITEMS.registerSimpleBlockItem(RETURN_CASING);

    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.IsolationFrameBlock> ISOLATION_FRAME = BLOCKS.registerBlock(
            "isolation_frame", io.github.tki_sor.veilmatics.server.IsolationFrameBlock::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ISOLATION_FRAME_ITEM = ITEMS.registerSimpleBlockItem(ISOLATION_FRAME);
    public static final DeferredBlock<VoxelPlantBlock> PLANT_FRAME = BLOCKS.registerBlock(
            "plant_frame", VoxelPlantBlock::frame, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PLANT_FRAME_ITEM = ITEMS.registerSimpleBlockItem(PLANT_FRAME);

    public static final DeferredBlock<DraftStackBlock> DRAFT_STACK = BLOCKS.registerBlock(
            "draft_stack", DraftStackBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DRAFT_STACK_ITEM = ITEMS.registerSimpleBlockItem(DRAFT_STACK);

    public static final DeferredBlock<ExhaustTurbineBlock> EXHAUST_TURBINE = BLOCKS.registerBlock(
            "exhaust_turbine", ExhaustTurbineBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> EXHAUST_TURBINE_ITEM = ITEMS.registerSimpleBlockItem(EXHAUST_TURBINE);

    public static final DeferredBlock<ThermopileBlock> THERMOPILE = BLOCKS.registerBlock(
            "thermopile", ThermopileBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> THERMOPILE_ITEM = ITEMS.registerSimpleBlockItem(THERMOPILE);

    public static final DeferredBlock<LavaLadleBlock> LAVA_LADLE = BLOCKS.registerBlock(
            "lava_ladle", LavaLadleBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LAVA_LADLE_ITEM = ITEMS.registerSimpleBlockItem(LAVA_LADLE);

    public static final DeferredBlock<RockCondenserBlock> ROCK_CONDENSER = BLOCKS.registerBlock(
            "rock_condenser", RockCondenserBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROCK_CONDENSER_ITEM = ITEMS.registerSimpleBlockItem(ROCK_CONDENSER);

    public static final DeferredBlock<HeatBridgeBlock> HEAT_BRIDGE = BLOCKS.registerBlock(
            "heat_bridge", HeatBridgeBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> HEAT_BRIDGE_ITEM = ITEMS.registerSimpleBlockItem(HEAT_BRIDGE);
    public static final DeferredBlock<RecuperatorBlock> RECUPERATOR = BLOCKS.registerBlock(
            "recuperator", RecuperatorBlock::new, p -> machine(p).noOcclusion().lightLevel(RecuperatorBlock::light));
    public static final DeferredItem<BlockItem> RECUPERATOR_ITEM = ITEMS.registerSimpleBlockItem(RECUPERATOR);

    public static final DeferredBlock<RidgeTurbineBlock> RIDGE_TURBINE = BLOCKS.registerBlock(
            "ridge_turbine", RidgeTurbineBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RIDGE_TURBINE_ITEM = ITEMS.registerSimpleBlockItem(RIDGE_TURBINE);

    public static final DeferredBlock<RidgeTurbineBlock> FOLDWING_TURBINE = BLOCKS.registerBlock(
            "foldwing_turbine", p -> new RidgeTurbineBlock(p, true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FOLDWING_TURBINE_ITEM = ITEMS.registerSimpleBlockItem(FOLDWING_TURBINE);

    public static final DeferredBlock<CasingPressBlock> CASING_PRESS = BLOCKS.registerBlock(
            "casing_press", CasingPressBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CASING_PRESS_ITEM = ITEMS.registerSimpleBlockItem(CASING_PRESS);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CasingDie>> CASING_DIE =
            ENTITIES.register("casing_press", () -> new BlockEntityType<>(CasingDie::new, CASING_PRESS.get()));

    public static final DeferredBlock<RollStandBlock> ROLL_STAND = BLOCKS.registerBlock(
            "roll_stand", RollStandBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredBlock<RollCastingBlock> ROLL_STAND_CASTING = BLOCKS.registerBlock(
            "roll_stand_casting", RollCastingBlock::new, p -> machine(p).noLootTable().noOcclusion().pushReaction(PushReaction.IMMOVEABLE));
    public static final DeferredItem<BlockItem> ROLL_STAND_ITEM = ITEMS.registerSimpleBlockItem(ROLL_STAND);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EnergyBuffer>> ENERGY_BUFFER =
            ENTITIES.register("energy_buffer", () -> new BlockEntityType<>(EnergyBuffer::mount,
                    DYNAMO_BEARING.get(), HEARTH_CHARGER.get(), QUENCH_HOOK.get(), FORGE_HOIST.get(), ROLL_BENDER.get(), SWITCHBOARD.get(), STORAGE_BAY.get(), INERTIA_SPINDLE.get(), GEARBOX_INLET.get(), WHEEL_BEARING.get(), ENGINE_MAIN_BEARING.get(), TRAIN_ALTERNATOR.get(), AIR_MANIFOLD.get(), AIR_RECEIVER.get(), PRESSURE_MANWAY.get(), PISTON_COMPRESSOR.get(), AIR_EXPANDER.get(), AIR_BOTTLE_DOCK.get(), FLYWHEEL_STARTER.get(), SUPPLY_YOKE.get(), RIVER_PUMP.get(), RELAY_PUMP.get(), REFLUX_STILL.get(), SHAFT_ALTERNATOR.get(), HEAD_RUNNER.get(), SPILL_WEIR.get(), WATER_WHEEL.get(), RIDGE_TURBINE.get(),
                    FOLDWING_TURBINE.get(), SAIL_BEARING.get(), THERMAL_BREAKER.get(), ROLL_STAND.get(),
                    POWERED_MINE.get(), AMETHYST_COLLECTOR.get(), MOON_CELL_GENERATOR.get(),
                    MOON_RESONATOR.get(), CAPACITOR_TAP.get(), ContentRegistry.WAREHOUSE_CONTROLLER.get(), ContentRegistry.NURSERY_LAMP.get()));

    public static final DeferredBlock<FinBankBlock> FIN_BANK = BLOCKS.registerBlock(
            "fin_bank", FinBankBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FIN_BANK_ITEM = ITEMS.registerSimpleBlockItem(FIN_BANK);
    public static final DeferredBlock<WetTowerBlock> WET_TOWER = BLOCKS.registerBlock(
            "wet_tower", WetTowerBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WET_TOWER_ITEM = ITEMS.registerSimpleBlockItem(WET_TOWER);
    public static final DeferredBlock<PipeStandBlock> PIPE_STAND = BLOCKS.registerBlock(
            "pipe_stand", PipeStandBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PIPE_STAND_ITEM = ITEMS.registerSimpleBlockItem(PIPE_STAND);
    public static final DeferredBlock<MoonPostBlock> MOON_POST = BLOCKS.registerBlock(
            "moon_post", MoonPostBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MOON_POST_ITEM = ITEMS.registerSimpleBlockItem(MOON_POST);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MoonPostEntity>> MOON_POST_ENTITY =
            ENTITIES.register("moon_post", () -> new BlockEntityType<>(MoonPostEntity::new, MOON_POST.get()));
    public static final DeferredBlock<PrismMirrorBlock> PRISM_MIRROR = BLOCKS.registerBlock(
            "prism_mirror", PrismMirrorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PRISM_MIRROR_ITEM = ITEMS.registerSimpleBlockItem(PRISM_MIRROR);
    public static final DeferredBlock<PrismSelectorBlock> PRISM_SELECTOR = BLOCKS.registerBlock(
            "prism_selector", PrismSelectorBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PRISM_SELECTOR_ITEM = ITEMS.registerSimpleBlockItem(PRISM_SELECTOR);
    public static final DeferredBlock<CraneRailBlock> CRANE_RAIL = BLOCKS.registerBlock(
            "crane_rail", CraneRailBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRANE_RAIL_ITEM = ITEMS.registerSimpleBlockItem(CRANE_RAIL);
    public static final DeferredBlock<MergeGateBlock> MERGE_GATE = BLOCKS.registerBlock(
            "merge_gate", MergeGateBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MERGE_GATE_ITEM = ITEMS.registerSimpleBlockItem(MERGE_GATE);

    public static final DeferredBlock<SpurArmBlock> SPUR_ARM = BLOCKS.registerBlock(
            "spur_arm", SpurArmBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPUR_ARM_ITEM = ITEMS.registerSimpleBlockItem(SPUR_ARM);
    public static final DeferredBlock<SpurArmBlock> SAMPLE_SORTER = BLOCKS.registerBlock(
            "sample_sorter", p -> new SpurArmBlock(p, true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SAMPLE_SORTER_ITEM = ITEMS.registerSimpleBlockItem(SAMPLE_SORTER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SpurArmEntity>> SPUR_ARM_ENTITY =
            ENTITIES.register("spur_arm", () -> new BlockEntityType<>(SpurArmEntity::new, SPUR_ARM.get(), SAMPLE_SORTER.get()));
    public static final DeferredBlock<CraneIndexerBlock> CRANE_INDEXER = BLOCKS.registerBlock(
            "crane_indexer", CraneIndexerBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRANE_INDEXER_ITEM = ITEMS.registerSimpleBlockItem(CRANE_INDEXER);
    public static final DeferredBlock<CraneStopBlock> CRANE_STOP = BLOCKS.registerBlock(
            "crane_stop", CraneStopBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRANE_STOP_ITEM = ITEMS.registerSimpleBlockItem(CRANE_STOP);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CraneStopEntity>> CRANE_STOP_ENTITY =
            ENTITIES.register("crane_stop", () -> new BlockEntityType<>(CraneStopEntity::new, CRANE_STOP.get()));
    public static final DeferredBlock<PointStandBlock> POINT_STAND = BLOCKS.registerBlock(
            "point_stand", PointStandBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> POINT_STAND_ITEM = ITEMS.registerSimpleBlockItem(POINT_STAND);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PointStandEntity>> POINT_STAND_ENTITY =
            ENTITIES.register("point_stand", () -> new BlockEntityType<>(PointStandEntity::new, POINT_STAND.get()));

    public static final DeferredBlock<LoadingYokeBlock> LOADING_YOKE = BLOCKS.registerBlock(
            "loading_yoke", LoadingYokeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOADING_YOKE_ITEM = ITEMS.registerSimpleBlockItem(LOADING_YOKE);
    public static final DeferredBlock<DispatchMastBlock> DISPATCH_MAST = BLOCKS.registerBlock(
            "dispatch_mast", DispatchMastBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DISPATCH_MAST_ITEM = ITEMS.registerSimpleBlockItem(DISPATCH_MAST);
    public static final DeferredBlock<WaysideLoaderBlock> WAYSIDE_LOADER = BLOCKS.registerBlock(
            "wayside_loader", WaysideLoaderBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAYSIDE_LOADER_ITEM = ITEMS.registerSimpleBlockItem(WAYSIDE_LOADER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RailFluidJunction.Header> RAIL_FLUID_HEADER =
            BLOCKS.registerBlock("rail_fluid_header",io.github.tki_sor.veilmatics.server.RailFluidJunction.Header::new,p -> machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RailFluidJunction> RAIL_FLUID_RISER =
            BLOCKS.registerBlock("rail_fluid_riser",io.github.tki_sor.veilmatics.server.RailFluidJunction::riser,p -> machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RailFluidJunction.Coupler> RAIL_FLUID_COUPLER =
            BLOCKS.registerBlock("rail_fluid_coupler",io.github.tki_sor.veilmatics.server.RailFluidJunction.Coupler::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RAIL_FLUID_HEADER_ITEM=ITEMS.registerSimpleBlockItem(RAIL_FLUID_HEADER);
    public static final DeferredItem<BlockItem> RAIL_FLUID_RISER_ITEM=ITEMS.registerSimpleBlockItem(RAIL_FLUID_RISER);
    public static final DeferredItem<BlockItem> RAIL_FLUID_COUPLER_ITEM=ITEMS.registerSimpleBlockItem(RAIL_FLUID_COUPLER);
    public static final DeferredBlock<TipplerPart> TIPPLER_RING = BLOCKS.registerBlock("tippler_ring", TipplerPart::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TIPPLER_RING_ITEM = ITEMS.registerSimpleBlockItem(TIPPLER_RING);
    public static final DeferredBlock<TipplerPart> TIPPLER_CRADLE = BLOCKS.registerBlock("tippler_cradle", TipplerPart::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TIPPLER_CRADLE_ITEM = ITEMS.registerSimpleBlockItem(TIPPLER_CRADLE);
    public static final DeferredBlock<TipplerPart.Motor> TIPPLER_DRIVE = BLOCKS.registerBlock("tippler_drive", TipplerPart.Motor::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TIPPLER_DRIVE_ITEM = ITEMS.registerSimpleBlockItem(TIPPLER_DRIVE);
    public static final DeferredBlock<ShuttleDockBlock> SHUTTLE_DOCK = BLOCKS.registerBlock(
            "shuttle_dock", ShuttleDockBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHUTTLE_DOCK_ITEM = ITEMS.registerSimpleBlockItem(SHUTTLE_DOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShuttleDockEntity>> SHUTTLE_DOCK_ENTITY =
            ENTITIES.register("shuttle_dock", () -> new BlockEntityType<>(ShuttleDockEntity::new, SHUTTLE_DOCK.get()));
    public static final DeferredBlock<RopeTurnBlock> ROPE_TURN = BLOCKS.registerBlock(
            "rope_turn", RopeTurnBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROPE_TURN_ITEM = ITEMS.registerSimpleBlockItem(ROPE_TURN);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RopeTurnEntity>> ROPE_TURN_ENTITY =
            ENTITIES.register("rope_turn", () -> new BlockEntityType<>(RopeTurnEntity::new, ROPE_TURN.get()));
    public static final DeferredBlock<RestockGaugeBlock> RESTOCK_GAUGE = BLOCKS.registerBlock(
            "restock_gauge", RestockGaugeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RESTOCK_GAUGE_ITEM = ITEMS.registerSimpleBlockItem(RESTOCK_GAUGE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RestockGaugeEntity>> RESTOCK_GAUGE_ENTITY =
            ENTITIES.register("restock_gauge", () -> new BlockEntityType<>(RestockGaugeEntity::new, RESTOCK_GAUGE.get()));

    public static final DeferredBlock<FreightDispatcherBlock> FREIGHT_DISPATCHER = BLOCKS.registerBlock(
            "freight_dispatcher", FreightDispatcherBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FREIGHT_DISPATCHER_ITEM = ITEMS.registerSimpleBlockItem(FREIGHT_DISPATCHER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FreightDispatcherEntity>> FREIGHT_DISPATCHER_ENTITY =
            ENTITIES.register("freight_dispatcher", () -> new BlockEntityType<>(FreightDispatcherEntity::new, FREIGHT_DISPATCHER.get()));
    public static final DeferredBlock<FreightGateBlock> FREIGHT_GATE = BLOCKS.registerBlock(
            "freight_gate", FreightGateBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FREIGHT_GATE_ITEM = ITEMS.registerSimpleBlockItem(FREIGHT_GATE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FreightGateEntity>> FREIGHT_GATE_ENTITY =
            ENTITIES.register("freight_gate", () -> new BlockEntityType<>(FreightGateEntity::new, FREIGHT_GATE.get()));
    public static final DeferredBlock<RopeLoaderBlock> ROPE_LOADER = BLOCKS.registerBlock(
            "rope_loader", RopeLoaderBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROPE_LOADER_ITEM = ITEMS.registerSimpleBlockItem(ROPE_LOADER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RopeLoaderEntity>> ROPE_LOADER_ENTITY =
            ENTITIES.register("rope_loader", () -> new BlockEntityType<>(RopeLoaderEntity::new, ROPE_LOADER.get()));
    public static final DeferredBlock<FreightHubBlock> FREIGHT_HUB = BLOCKS.registerBlock(
            "freight_hub", FreightHubBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FREIGHT_HUB_ITEM = ITEMS.registerSimpleBlockItem(FREIGHT_HUB);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FreightHubEntity>> FREIGHT_HUB_ENTITY =
            ENTITIES.register("freight_hub", () -> new BlockEntityType<>(FreightHubEntity::new, FREIGHT_HUB.get()));
    public static final DeferredBlock<FreightGalleryBlock> FREIGHT_GALLERY = BLOCKS.registerBlock(
            "freight_gallery", FreightGalleryBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FREIGHT_GALLERY_ITEM = ITEMS.registerSimpleBlockItem(FREIGHT_GALLERY);
    public static final DeferredBlock<RopeMastBlock> ROPE_MAST = BLOCKS.registerBlock(
            "rope_mast", RopeMastBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROPE_MAST_ITEM = ITEMS.registerSimpleBlockItem(ROPE_MAST);
    public static final DeferredBlock<RopewayStationBlock> ROPEWAY_STATION = BLOCKS.registerBlock(
            "ropeway_station", RopewayStationBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ROPEWAY_STATION_ITEM = ITEMS.registerSimpleBlockItem(ROPEWAY_STATION);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RopewayStationEntity>> ROPEWAY_STATION_ENTITY =
            ENTITIES.register("ropeway_station", () -> new BlockEntityType<>(RopewayStationEntity::new, ROPEWAY_STATION.get()));
    public static final DeferredBlock<BridgeCraneBlock> BRIDGE_CRANE = BLOCKS.registerBlock(
            "bridge_crane", BridgeCraneBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BRIDGE_CRANE_ITEM = ITEMS.registerSimpleBlockItem(BRIDGE_CRANE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BridgeCraneEntity>> BRIDGE_CRANE_ENTITY =
            ENTITIES.register("bridge_crane", () -> new BlockEntityType<>(BridgeCraneEntity::new, BRIDGE_CRANE.get()));
    public static final DeferredBlock<Block> MILL_FLOOR = BLOCKS.registerBlock(
            "mill_floor", Block::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> MILL_FLOOR_ITEM = ITEMS.registerSimpleBlockItem(MILL_FLOOR);
    public static final DeferredBlock<AzimuthTileBlock> AZIMUTH_TILE = BLOCKS.registerBlock(
            "azimuth_tile", AzimuthTileBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> AZIMUTH_TILE_ITEM = ITEMS.registerSimpleBlockItem(AZIMUTH_TILE);
    public static final DeferredBlock<BayPanelBlock> BAY_PANEL = BLOCKS.registerBlock(
            "bay_panel", BayPanelBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> BAY_PANEL_ITEM = ITEMS.registerSimpleBlockItem(BAY_PANEL);
    public static final DeferredBlock<PierColumnBlock> PIER_COLUMN = BLOCKS.registerBlock(
            "pier_column", PierColumnBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PIER_COLUMN_ITEM = ITEMS.registerSimpleBlockItem(PIER_COLUMN);
    public static final DeferredBlock<GalleryTrussBlock> GALLERY_TRUSS = BLOCKS.registerBlock(
            "gallery_truss", GalleryTrussBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GALLERY_TRUSS_ITEM = ITEMS.registerSimpleBlockItem(GALLERY_TRUSS);
    public static final DeferredBlock<GalleryStepsBlock> GALLERY_STEPS = BLOCKS.registerBlock(
            "gallery_steps", GalleryStepsBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GALLERY_STEPS_ITEM = ITEMS.registerSimpleBlockItem(GALLERY_STEPS);
    public static final DeferredBlock<ServiceDeckBlock> SERVICE_DECK = BLOCKS.registerBlock(
            "service_deck", ServiceDeckBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SERVICE_DECK_ITEM = ITEMS.registerSimpleBlockItem(SERVICE_DECK);
    public static final DeferredBlock<FenceBlock> GUARD_RAIL = BLOCKS.registerBlock(
            "guard_rail", FenceBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GUARD_RAIL_ITEM = ITEMS.registerSimpleBlockItem(GUARD_RAIL);
    public static final DeferredBlock<CallBoardBlock> CALL_BOARD = BLOCKS.registerBlock(
            "call_board", CallBoardBlock::new, p -> machine(p).noOcclusion().lightLevel(CallBoardBlock::light));
    public static final DeferredItem<BlockItem> CALL_BOARD_ITEM = ITEMS.registerSimpleBlockItem(CALL_BOARD);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CallBoardEntity>> CALL_FRAME =
            ENTITIES.register("call_frame", () -> new BlockEntityType<>(CallBoardEntity::new, CALL_BOARD.get()));
    public static final DeferredBlock<TapeSplicerBlock> TAPE_SPLICER = BLOCKS.registerBlock(
            "tape_splicer", TapeSplicerBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TAPE_SPLICER_ITEM = ITEMS.registerSimpleBlockItem(TAPE_SPLICER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TapeSplicerEntity>> SPLICE_BED =
            ENTITIES.register("splice_bed", () -> new BlockEntityType<>(TapeSplicerEntity::new, TAPE_SPLICER.get()));
    public static final DeferredBlock<RatioBalanceBlock> RATIO_BALANCE = BLOCKS.registerBlock(
            "ratio_balance", RatioBalanceBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RATIO_BALANCE_ITEM = ITEMS.registerSimpleBlockItem(RATIO_BALANCE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RatioBalanceEntity>> WEIGHBEAM =
            ENTITIES.register("weighbeam", () -> new BlockEntityType<>(RatioBalanceEntity::new, RATIO_BALANCE.get()));
    public static final DeferredBlock<ShiftClockBlock> SHIFT_CLOCK = BLOCKS.registerBlock(
            "shift_clock", ShiftClockBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHIFT_CLOCK_ITEM = ITEMS.registerSimpleBlockItem(SHIFT_CLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShiftClockEntity>> SHIFT_ESCAPEMENT =
            ENTITIES.register("shift_escapement", () -> new BlockEntityType<>(ShiftClockEntity::new, SHIFT_CLOCK.get()));
    public static final DeferredBlock<IndicatorRodBlock> INDICATOR_ROD = BLOCKS.registerBlock(
            "indicator_rod", IndicatorRodBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> INDICATOR_ROD_ITEM = ITEMS.registerSimpleBlockItem(INDICATOR_ROD);
    public static final DeferredBlock<FlapBoardBlock> FLAP_BOARD = BLOCKS.registerBlock(
            "flap_board", FlapBoardBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLAP_BOARD_ITEM = ITEMS.registerSimpleBlockItem(FLAP_BOARD);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlapBoardEntity>> FLAP_REGISTER =
            ENTITIES.register("flap_register", () -> new BlockEntityType<>(FlapBoardEntity::new, FLAP_BOARD.get()));
    public static final DeferredBlock<WitnessRelayBlock> WITNESS_RELAY = BLOCKS.registerBlock(
            "witness_relay", WitnessRelayBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WITNESS_RELAY_ITEM = ITEMS.registerSimpleBlockItem(WITNESS_RELAY);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WitnessRelayEntity>> WITNESS_COIL =
            ENTITIES.register("witness_coil", () -> new BlockEntityType<>(WitnessRelayEntity::new, WITNESS_RELAY.get()));
    public static final DeferredBlock<DeviationRelayBlock> DEVIATION_RELAY = BLOCKS.registerBlock(
            "deviation_relay", DeviationRelayBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DEVIATION_RELAY_ITEM = ITEMS.registerSimpleBlockItem(DEVIATION_RELAY);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviationRelayEntity>> DEVIATION_COIL =
            ENTITIES.register("deviation_coil", () -> new BlockEntityType<>(DeviationRelayEntity::new, DEVIATION_RELAY.get()));
    public static final DeferredBlock<FlowVaneBlock> FLOW_VANE = BLOCKS.registerBlock(
            "flow_vane", FlowVaneBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLOW_VANE_ITEM = ITEMS.registerSimpleBlockItem(FLOW_VANE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlowVane>> VANE_SPINDLE =
            ENTITIES.register("vane_spindle", () -> new BlockEntityType<>(FlowVane::new, FLOW_VANE.get()));
    public static final DeferredBlock<FlowPlotterBlock> FLOW_PLOTTER = BLOCKS.registerBlock(
            "flow_plotter", FlowPlotterBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLOW_PLOTTER_ITEM = ITEMS.registerSimpleBlockItem(FLOW_PLOTTER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlowPlotter>> PLOT_DRUM =
            ENTITIES.register("plot_drum", () -> new BlockEntityType<>(FlowPlotter::new, FLOW_PLOTTER.get()));
    public static final DeferredBlock<SplitYokeBlock> SPLIT_YOKE = BLOCKS.registerBlock(
            "split_yoke", SplitYokeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPLIT_YOKE_ITEM = ITEMS.registerSimpleBlockItem(SPLIT_YOKE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SplitYoke>> YOKE_PIVOT =
            ENTITIES.register("yoke_pivot", () -> new BlockEntityType<>(SplitYoke::new, SPLIT_YOKE.get()));
    public static final DeferredBlock<TapeDeckBlock> TAPE_DECK = BLOCKS.registerBlock(
            "tape_deck", TapeDeckBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TAPE_DECK_ITEM = ITEMS.registerSimpleBlockItem(TAPE_DECK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TapeDeckEntity>> TAPE_DRIVE =
            ENTITIES.register("tape_drive", () -> new BlockEntityType<>(TapeDeckEntity::new, TAPE_DECK.get()));
    public static final DeferredBlock<ChartRecorderBlock> CHART_RECORDER = BLOCKS.registerBlock(
            "chart_recorder", ChartRecorderBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CHART_RECORDER_ITEM = ITEMS.registerSimpleBlockItem(CHART_RECORDER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChartRecorderEntity>> PEN_BANK =
            ENTITIES.register("pen_bank", () -> new BlockEntityType<>(ChartRecorderEntity::new, CHART_RECORDER.get()));
    public static final DeferredItem<Item> SILICA_PLATE = ITEMS.registerSimpleItem("silica_plate");
    public static final DeferredItem<Item> LENS_BLANK = ITEMS.registerSimpleItem("lens_blank");
    public static final DeferredBlock<CrystalRetortBlock> CRYSTAL_RETORT = BLOCKS.registerBlock(
            "crystal_retort", CrystalRetortBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRYSTAL_RETORT_ITEM = ITEMS.registerSimpleBlockItem(CRYSTAL_RETORT);
    public static final DeferredBlock<CanopyOpticBlock> CANOPY_OPTIC = BLOCKS.registerBlock(
            "canopy_optic", CanopyOpticBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CANOPY_OPTIC_ITEM = ITEMS.registerSimpleBlockItem(CANOPY_OPTIC);
    public static final DeferredBlock<CoppiceMillBlock> COPPICE_MILL = BLOCKS.registerBlock(
            "coppice_mill", CoppiceMillBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COPPICE_MILL_ITEM = ITEMS.registerSimpleBlockItem(COPPICE_MILL);
    public static final DeferredBlock<CoppiceBedBlock> COPPICE_BED = BLOCKS.registerBlock(
            "coppice_bed", CoppiceBedBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COPPICE_BED_ITEM = ITEMS.registerSimpleBlockItem(COPPICE_BED);
    public static final DeferredBlock<GlassKilnBlock> GLASS_KILN = BLOCKS.registerBlock(
            "glass_kiln", GlassKilnBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GLASS_KILN_ITEM = ITEMS.registerSimpleBlockItem(GLASS_KILN);
    public static final DeferredBlock<AnnealingRollBlock> ANNEALING_ROLL = BLOCKS.registerBlock(
            "annealing_roll", AnnealingRollBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ANNEALING_ROLL_ITEM = ITEMS.registerSimpleBlockItem(ANNEALING_ROLL);
    public static final DeferredBlock<DraughtDuctBlock> EXHAUST_DUCT = BLOCKS.registerBlock(
            "exhaust_duct", DraughtDuctBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> EXHAUST_DUCT_ITEM = ITEMS.registerSimpleBlockItem(EXHAUST_DUCT);

    public static final DeferredBlock<CoolingHoodBlock> COOLING_HOOD = BLOCKS.registerBlock(
            "cooling_hood", CoolingHoodBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COOLING_HOOD_ITEM = ITEMS.registerSimpleBlockItem(COOLING_HOOD);
    public static final DeferredBlock<BucketDockBlock> BUCKET_DOCK = BLOCKS.registerBlock(
            "bucket_dock", BucketDockBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BUCKET_DOCK_ITEM = ITEMS.registerSimpleBlockItem(BUCKET_DOCK);
    public static final DeferredItem<Item> COMPRESSED_AIR_FLASK=ITEMS.registerItem("compressed_air_flask",Item::new,p->p.stacksTo(8));
    public static final DeferredItem<Item> EMPTY_CANISTER =
            ITEMS.registerItem("empty_canister", Item::new, p -> p.stacksTo(8));
    public static final DeferredItem<Item> RINSE_CANISTER=ITEMS.registerItem("rinse_canister",Item::new,p->p.stacksTo(1));
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RinsePart.Mouth> CARBON_FILTER=BLOCKS.registerBlock("carbon_filter",p->new io.github.tki_sor.veilmatics.server.RinsePart.Mouth(p,false),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CARBON_FILTER_ITEM=ITEMS.registerSimpleBlockItem(CARBON_FILTER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RinsePart.Column> ION_COLUMN=BLOCKS.registerBlock("ion_column",io.github.tki_sor.veilmatics.server.RinsePart.Column::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ION_COLUMN_ITEM=ITEMS.registerSimpleBlockItem(ION_COLUMN);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.RinsePart.Mouth> RINSE_HEAD=BLOCKS.registerBlock("rinse_head",p->new io.github.tki_sor.veilmatics.server.RinsePart.Mouth(p,true),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RINSE_HEAD_ITEM=ITEMS.registerSimpleBlockItem(RINSE_HEAD);
    public static final DeferredItem<Item> WATER_CANISTER =
            ITEMS.registerItem("water_canister", Item::new, p -> p.stacksTo(1));
    public static final DeferredBlock<OpticalSpindleBlock> OPTICAL_SPINDLE = BLOCKS.registerBlock(
            "optical_spindle", OpticalSpindleBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> OPTICAL_SPINDLE_ITEM = ITEMS.registerSimpleBlockItem(OPTICAL_SPINDLE);
    public static final DeferredBlock<OpticalPolisherBlock> OPTICAL_POLISHER = BLOCKS.registerBlock(
            "optical_polisher", OpticalPolisherBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> OPTICAL_POLISHER_ITEM = ITEMS.registerSimpleBlockItem(OPTICAL_POLISHER);
    public static final DeferredBlock<PlatingBathBlock> PLATING_BATH = BLOCKS.registerBlock(
            "plating_bath", PlatingBathBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> PLATING_BATH_ITEM = ITEMS.registerSimpleBlockItem(PLATING_BATH);
    public static final DeferredBlock<CrystalBedBlock> CRYSTAL_BED = BLOCKS.registerBlock(
            "crystal_bed", CrystalBedBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CRYSTAL_BED_ITEM = ITEMS.registerSimpleBlockItem(CRYSTAL_BED);
    public static final DeferredItem<FlowChartItem> FLOW_CHART =
            ITEMS.registerItem("flow_chart", FlowChartItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<ShiftCardItem> SHIFT_CARD =
            ITEMS.registerItem("shift_card", ShiftCardItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<DemandSlipItem> DEMAND_SLIP =
            ITEMS.registerItem("demand_slip", DemandSlipItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<TraceRollItem> TRACE_ROLL =
            ITEMS.registerItem("trace_roll", TraceRollItem::new, p -> p.stacksTo(1));
    public static final DeferredBlock<GapWatchBlock> GAP_WATCH = BLOCKS.registerBlock(
            "gap_watch", GapWatchBlock::new, p -> machine(p).noOcclusion().lightLevel(GapWatchBlock::light));
    public static final DeferredItem<BlockItem> GAP_WATCH_ITEM = ITEMS.registerSimpleBlockItem(GAP_WATCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GapWatchEntity>> GAP_DRIVE =
            ENTITIES.register("gap_drive", () -> new BlockEntityType<>(GapWatchEntity::new, GAP_WATCH.get()));
    public static final DeferredBlock<CamDrumBlock> CAM_DRUM = BLOCKS.registerBlock(
            "cam_drum", CamDrumBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CAM_DRUM_ITEM = ITEMS.registerSimpleBlockItem(CAM_DRUM);
    public static final DeferredItem<PunchedStripItem> PUNCHED_STRIP =
            ITEMS.registerItem("punched_strip", PunchedStripItem::new, p -> p.stacksTo(16));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CamDrumEntity>> CAM_DRIVE =
            ENTITIES.register("cam_drive", () -> new BlockEntityType<>(CamDrumEntity::new, CAM_DRUM.get()));
    public static final DeferredBlock<RouteFlagBlock> ROUTE_FLAG = BLOCKS.registerBlock(
            "route_flag", RouteFlagBlock::new, p -> machine(p).noOcclusion().lightLevel(RouteFlagBlock::light));
    public static final DeferredItem<BlockItem> ROUTE_FLAG_ITEM = ITEMS.registerSimpleBlockItem(ROUTE_FLAG);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RouteFlagEntity>> ROUTE_INDICATOR =
            ENTITIES.register("route_indicator", () -> new BlockEntityType<>(RouteFlagEntity::new, ROUTE_FLAG.get()));
    public static final DeferredBlock<LineSemaphoreBlock> LINE_SEMAPHORE = BLOCKS.registerBlock(
            "line_semaphore", LineSemaphoreBlock::new,
            p -> machine(p).noOcclusion().lightLevel(LineSemaphoreBlock::light));
    public static final DeferredItem<BlockItem> LINE_SEMAPHORE_ITEM = ITEMS.registerSimpleBlockItem(LINE_SEMAPHORE);
    public static final DeferredBlock<HeronLampBlock> HERON_LAMP = BLOCKS.registerBlock(
            "heron_lamp", HeronLampBlock::new, p -> machine(p).noOcclusion().lightLevel(state -> 14));
    public static final DeferredItem<BlockItem> HERON_LAMP_ITEM = ITEMS.registerSimpleBlockItem(HERON_LAMP);
    public static final DeferredBlock<WorkLampBlock> WORK_LAMP = BLOCKS.registerBlock(
            "work_lamp", WorkLampBlock::new,
            p -> machine(p).noOcclusion().lightLevel(state -> state.getValue(WorkLampBlock.LIT) ? 14 : 0));
    public static final DeferredItem<BlockItem> WORK_LAMP_ITEM = ITEMS.registerSimpleBlockItem(WORK_LAMP);
    public static final DeferredBlock<YardLightBlock> YARD_LIGHT = BLOCKS.registerBlock(
            "yard_light", YardLightBlock::new, p -> machine(p).noOcclusion().lightLevel(YardLightBlock::light));
    public static final DeferredItem<BlockItem> YARD_LIGHT_ITEM = ITEMS.registerSimpleBlockItem(YARD_LIGHT);
    public static final DeferredBlock<YardLightBlock.Receiver> YARD_LENS = BLOCKS.registerBlock(
            "yard_lens", YardLightBlock.Receiver::new,
            p -> machine(p).noOcclusion().lightLevel(YardLightBlock.Receiver::light));
    public static final DeferredItem<BlockItem> YARD_LENS_ITEM = ITEMS.registerSimpleBlockItem(YARD_LENS);

    public static final DeferredBlock<BandingBlock> BANDER = BLOCKS.registerBlock(
            "bander", BandingBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> BANDER_ITEM = ITEMS.registerSimpleBlockItem(BANDER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BandingEntity>> BANDING_DRIVE =
            ENTITIES.register("banding_drive", () -> new BlockEntityType<>(BandingEntity::new, BANDER.get()));
    public static final DeferredBlock<BlueprintBenchBlock> BLUEPRINT_BENCH = BLOCKS.registerBlock(
            "blueprint_bench", BlueprintBenchBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> BLUEPRINT_BENCH_ITEM = ITEMS.registerSimpleBlockItem(BLUEPRINT_BENCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BlueprintEntity>> BLUEPRINT_ROLLER =
            ENTITIES.register("blueprint_roller", () -> new BlockEntityType<>(BlueprintEntity::new, true, BLUEPRINT_BENCH.get()));
    public static final DeferredBlock<PhaseLensBlock> PHASE_LENS = BLOCKS.registerBlock(
            "phase_lens", PhaseLensBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> PHASE_LENS_ITEM = ITEMS.registerSimpleBlockItem(PHASE_LENS);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PavilionBlock.Head> RESEARCH_PAVILION = BLOCKS.registerBlock(
            "research_pavilion", io.github.tki_sor.veilmatics.server.PavilionBlock.Head::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RESEARCH_PAVILION_ITEM = ITEMS.registerSimpleBlockItem(RESEARCH_PAVILION);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PavilionBlock.Rail> ANALYSIS_BUS = BLOCKS.registerBlock(
            "analysis_bus", io.github.tki_sor.veilmatics.server.PavilionBlock.Rail::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ANALYSIS_BUS_ITEM = ITEMS.registerSimpleBlockItem(ANALYSIS_BUS);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PavilionBlock.Bay> SPECIMEN_BAY = BLOCKS.registerBlock(
            "specimen_bay", io.github.tki_sor.veilmatics.server.PavilionBlock.Bay::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPECIMEN_BAY_ITEM = ITEMS.registerSimpleBlockItem(SPECIMEN_BAY);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.PavilionBlock.Feed> SPECIMEN_FEED = BLOCKS.registerBlock(
            "specimen_feed", io.github.tki_sor.veilmatics.server.PavilionBlock.Feed::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPECIMEN_FEED_ITEM = ITEMS.registerSimpleBlockItem(SPECIMEN_FEED);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<io.github.tki_sor.veilmatics.server.PavilionSupply>> PAVILION_SUPPLY =
            ENTITIES.register("pavilion_supply", () -> new BlockEntityType<>(io.github.tki_sor.veilmatics.server.PavilionSupply::new, RESEARCH_PAVILION.get(), SPECIMEN_FEED.get()));
    public static final DeferredBlock<IndustrialAnalyzerBlock> INDUSTRIAL_ANALYZER = BLOCKS.registerBlock(
            "industrial_analyzer", IndustrialAnalyzerBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> INDUSTRIAL_ANALYZER_ITEM = ITEMS.registerSimpleBlockItem(INDUSTRIAL_ANALYZER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AnalyzerEntity>> ANALYZER =
            ENTITIES.register("industrial_analyzer", () -> new BlockEntityType<>(AnalyzerEntity::new, INDUSTRIAL_ANALYZER.get(), SPECIMEN_BAY.get()));
    public static final DeferredBlock<SampleTrackBlock> SAMPLE_TRACK = BLOCKS.registerBlock(
            "sample_track", SampleTrackBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> SAMPLE_TRACK_ITEM = ITEMS.registerSimpleBlockItem(SAMPLE_TRACK);
    public static final DeferredBlock<SampleCarouselBlock> SAMPLE_CAROUSEL = BLOCKS.registerBlock(
            "sample_carousel", SampleCarouselBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> SAMPLE_CAROUSEL_ITEM = ITEMS.registerSimpleBlockItem(SAMPLE_CAROUSEL);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SampleCarouselEntity>> CAROUSEL =
            ENTITIES.register("sample_carousel", () -> new BlockEntityType<>(SampleCarouselEntity::new, SAMPLE_CAROUSEL.get()));
    public static final DeferredBlock<PickingBenchBlock> PICKING_BENCH = BLOCKS.registerBlock(
            "picking_bench", PickingBenchBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> PICKING_BENCH_ITEM = ITEMS.registerSimpleBlockItem(PICKING_BENCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PickingEntity>> PICKING_TRAY =
            ENTITIES.register("picking_tray", () -> new BlockEntityType<>(PickingEntity::new, PICKING_BENCH.get()));
    public static final DeferredBlock<DispatchTableBlock> DISPATCH_TABLE = BLOCKS.registerBlock(
            "dispatch_table", DispatchTableBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> DISPATCH_TABLE_ITEM = ITEMS.registerSimpleBlockItem(DISPATCH_TABLE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DispatchTableEntity>> DISPATCH_ARM =
            ENTITIES.register("dispatch_arm", () -> new BlockEntityType<>(DispatchTableEntity::new, DISPATCH_TABLE.get()));
    public static final DeferredBlock<CaseRollerBlock> CASE_ROLLER = BLOCKS.registerBlock(
            "case_roller", CaseRollerBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> CASE_ROLLER_ITEM = ITEMS.registerSimpleBlockItem(CASE_ROLLER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CaseRollerEntity>> ROLLER_DRUM =
            ENTITIES.register("roller_drum", () -> new BlockEntityType<>(CaseRollerEntity::new, CASE_ROLLER.get()));
    public static final DeferredBlock<AssemblyGantryBlock> ASSEMBLY_GANTRY = BLOCKS.registerBlock(
            "assembly_gantry", AssemblyGantryBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> ASSEMBLY_GANTRY_ITEM = ITEMS.registerSimpleBlockItem(ASSEMBLY_GANTRY);
    public static final DeferredBlock<KitTrussBlock> KITTING_RAIL = BLOCKS.registerBlock(
            "kitting_rail", p -> new KitTrussBlock(p, false), properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> KITTING_RAIL_ITEM = ITEMS.registerSimpleBlockItem(KITTING_RAIL);
    public static final DeferredBlock<KitTrussBlock> STOCK_GRIP = BLOCKS.registerBlock(
            "stock_grip", p -> new KitTrussBlock(p, true), properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> STOCK_GRIP_ITEM = ITEMS.registerSimpleBlockItem(STOCK_GRIP);
    public static final DeferredBlock<AssemblyIndexerBlock> ASSEMBLY_INDEXER=BLOCKS.registerBlock("assembly_indexer",AssemblyIndexerBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ASSEMBLY_INDEXER_ITEM=ITEMS.registerSimpleBlockItem(ASSEMBLY_INDEXER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<IndexCarrier>> ASSEMBLY_INDEX_CARRIER=ENTITIES.register("assembly_index_carrier",()->new BlockEntityType<>(IndexCarrier::new,ASSEMBLY_INDEXER.get()));
    public static final DeferredBlock<Block> ASSEMBLY_NEST=BLOCKS.registerBlock("assembly_nest",p->new io.github.tki_sor.veilmatics.server.IndexerAttachment(p,false),p->machine(p).noOcclusion().dynamicShape());
    public static final DeferredItem<BlockItem> ASSEMBLY_NEST_ITEM=ITEMS.registerSimpleBlockItem(ASSEMBLY_NEST);
    public static final DeferredBlock<Block> ASSEMBLY_RAM=BLOCKS.registerBlock("assembly_ram",p->new io.github.tki_sor.veilmatics.server.IndexerAttachment(p,true),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ASSEMBLY_RAM_ITEM=ITEMS.registerSimpleBlockItem(ASSEMBLY_RAM);

    public static final DeferredBlock<PreassemblyHeadBlock> PREASSEMBLY_HEAD = BLOCKS.registerBlock(
            "preassembly_head", PreassemblyHeadBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> PREASSEMBLY_HEAD_ITEM = ITEMS.registerSimpleBlockItem(PREASSEMBLY_HEAD);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PreassemblyHeadEntity>> PREASSEMBLY_RAM =
            ENTITIES.register("preassembly_ram", () -> new BlockEntityType<>(PreassemblyHeadEntity::new, PREASSEMBLY_HEAD.get()));
    public static final DeferredBlock<AssemblyOutfeedBlock> ASSEMBLY_OUTFEED = BLOCKS.registerBlock(
            "assembly_outfeed", AssemblyOutfeedBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> ASSEMBLY_OUTFEED_ITEM = ITEMS.registerSimpleBlockItem(ASSEMBLY_OUTFEED);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AssemblyOutfeedEntity>> ASSEMBLY_SHUTTLE =
            ENTITIES.register("assembly_shuttle", () -> new BlockEntityType<>(AssemblyOutfeedEntity::new, ASSEMBLY_OUTFEED.get()));
    public static final DeferredBlock<LocatorTableBlock> LOCATOR_TABLE = BLOCKS.registerBlock(
            "locator_table", LocatorTableBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredBlock<JigTableBlock> JIG_TABLE = BLOCKS.registerBlock(
            "jig_table", JigTableBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredBlock<OrderRackBlock> ORDER_RACK = BLOCKS.registerBlock(
            "order_rack", OrderRackBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredBlock<DieDrumBlock> DIE_DRUM = BLOCKS.registerBlock(
            "die_drum", DieDrumBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredBlock<StockCarouselBlock> STOCK_CAROUSEL = BLOCKS.registerBlock(
            "stock_carousel", StockCarouselBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> STOCK_CAROUSEL_ITEM = ITEMS.registerSimpleBlockItem(STOCK_CAROUSEL);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StockCarouselEntity>> CAROUSEL_SPINDLE =
            ENTITIES.register("carousel_spindle", () -> new BlockEntityType<>(StockCarouselEntity::new, STOCK_CAROUSEL.get()));
    public static final DeferredBlock<DemandFeederBlock> DEMAND_FEEDER = BLOCKS.registerBlock(
            "demand_feeder", DemandFeederBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> LOCATOR_TABLE_ITEM = ITEMS.registerSimpleBlockItem(LOCATOR_TABLE);
    public static final DeferredItem<BlockItem> JIG_TABLE_ITEM = ITEMS.registerSimpleBlockItem(JIG_TABLE);
    public static final DeferredItem<BlockItem> ORDER_RACK_ITEM = ITEMS.registerSimpleBlockItem(ORDER_RACK);
    public static final DeferredItem<BlockItem> DIE_DRUM_ITEM = ITEMS.registerSimpleBlockItem(DIE_DRUM);
    public static final DeferredItem<BlockItem> DEMAND_FEEDER_ITEM = ITEMS.registerSimpleBlockItem(DEMAND_FEEDER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LocatorTableEntity>> LOCATOR_SLIDE =
            ENTITIES.register("locator_slide", () -> new BlockEntityType<>(LocatorTableEntity::new, LOCATOR_TABLE.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<JigTableEntity>> JIG_SHUTTLE =
            ENTITIES.register("jig_shuttle", () -> new BlockEntityType<>(JigTableEntity::new, JIG_TABLE.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OrderRackEntity>> ORDER_RACK_HEAD =
            ENTITIES.register("order_rack_head", () -> new BlockEntityType<>(OrderRackEntity::new, ORDER_RACK.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DieDrumEntity>> DIE_HEAD =
            ENTITIES.register("die_head", () -> new BlockEntityType<>(DieDrumEntity::new, DIE_DRUM.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DemandFeederEntity>> DEMAND_SHUTTLE =
            ENTITIES.register("demand_shuttle", () -> new BlockEntityType<>(DemandFeederEntity::new, DEMAND_FEEDER.get()));

    public static final DeferredBlock<BucketPlant.Boot> BUCKET_BOOT=BLOCKS.registerBlock("bucket_boot",BucketPlant.Boot::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<BucketPlant.Guide> BUCKET_CHAIN_SECTION=BLOCKS.registerBlock("bucket_chain_section",BucketPlant.Guide::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<BucketPlant.Head> BUCKET_ELEVATOR_HEAD=BLOCKS.registerBlock("bucket_elevator_head",BucketPlant.Head::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BUCKET_BOOT_ITEM=ITEMS.registerSimpleBlockItem(BUCKET_BOOT);
    public static final DeferredItem<BlockItem> BUCKET_CHAIN_SECTION_ITEM=ITEMS.registerSimpleBlockItem(BUCKET_CHAIN_SECTION);
    public static final DeferredItem<BlockItem> BUCKET_ELEVATOR_HEAD_ITEM=ITEMS.registerSimpleBlockItem(BUCKET_ELEVATOR_HEAD);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<BucketFlight>> BUCKET_FLIGHT=ENTITIES.register("bucket_flight",()->new BlockEntityType<>(BucketFlight::new,BUCKET_BOOT.get()));
    public static final DeferredBlock<TransferTrayBlock> TRANSFER_TRAY = BLOCKS.registerBlock(
            "transfer_tray", TransferTrayBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> TRANSFER_TRAY_ITEM = ITEMS.registerSimpleBlockItem(TRANSFER_TRAY);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TransferTrayEntity>> TRAY_CELLS =
            ENTITIES.register("tray_cells", () -> new BlockEntityType<>(TransferTrayEntity::new, TRANSFER_TRAY.get()));
    public static final DeferredBlock<PickerArmBlock> PICKER_ARM = BLOCKS.registerBlock(
            "picker_arm", PickerArmBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> PICKER_ARM_ITEM = ITEMS.registerSimpleBlockItem(PICKER_ARM);
    public static final DeferredItem<RotaryGripperItem> ROTARY_GRIPPER =
            ITEMS.registerItem("rotary_gripper", RotaryGripperItem::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PickerArmEntity>> PICKER_SERVO =
            ENTITIES.register("picker_servo", () -> new BlockEntityType<>(PickerArmEntity::new, PICKER_ARM.get()));

    public static final DeferredBlock<StackerBlock> STACKER = BLOCKS.registerBlock(
            "stacker", StackerBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> STACKER_ITEM = ITEMS.registerSimpleBlockItem(STACKER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StackerEntity>> STACKER_CARRIAGE =
            ENTITIES.register("stacker_carriage", () -> new BlockEntityType<>(StackerEntity::new, STACKER.get()));
    public static final DeferredBlock<PalletRackBlock> PALLET_RACK = BLOCKS.registerBlock(
            "pallet_rack", PalletRackBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> PALLET_RACK_ITEM = ITEMS.registerSimpleBlockItem(PALLET_RACK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PalletRackEntity>> PALLET_STORE =
            ENTITIES.register("pallet_store", () -> new BlockEntityType<>(PalletRackEntity::new, PALLET_RACK.get()));
    public static final DeferredBlock<WorksCrateBlock> WORKS_CRATE = BLOCKS.registerBlock(
            "works_crate", WorksCrateBlock::new, ContentRegistry::machine);
    public static final DeferredItem<BlockItem> WORKS_CRATE_ITEM = ITEMS.registerSimpleBlockItem(WORKS_CRATE);
    public static final DeferredBlock<TwinOutfeedBlock> TWIN_OUTFEED = BLOCKS.registerBlock(
            "twin_outfeed", TwinOutfeedBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> TWIN_OUTFEED_ITEM = ITEMS.registerSimpleBlockItem(TWIN_OUTFEED);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TwinOutfeedEntity>> TWIN_WINGS =
            ENTITIES.register("twin_wings", () -> new BlockEntityType<>(TwinOutfeedEntity::new, TWIN_OUTFEED.get()));

    public static final DeferredBlock<WeighPanBlock> WEIGH_PAN = BLOCKS.registerBlock(
            "weigh_pan", WeighPanBlock::new, properties -> machine(properties).noOcclusion());
    public static final DeferredItem<BlockItem> WEIGH_PAN_ITEM = ITEMS.registerSimpleBlockItem(WEIGH_PAN);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WeighPanEntity>> WEIGH_PAN_BED =
            ENTITIES.register("weigh_pan_bed", () -> new BlockEntityType<>(WeighPanEntity::new, WEIGH_PAN.get()));
    public static final DeferredBlock<InsetLampBlock> INSET_LAMP = BLOCKS.registerBlock(
            "inset_lamp", InsetLampBlock::new,
            p -> machine(p).lightLevel(state -> state.getValue(WorkLampBlock.LIT) ? 11 : 0));
    public static final DeferredItem<BlockItem> INSET_LAMP_ITEM = ITEMS.registerSimpleBlockItem(INSET_LAMP);

    public static final DeferredBlock<FluidPipeBlock> FLUID_PIPE = BLOCKS.registerBlock(
            "fluid_pipe", FluidPipeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLUID_PIPE_ITEM = ITEMS.registerSimpleBlockItem(FLUID_PIPE);
    public static final DeferredBlock<SaddlePipeBlock> SADDLE_PIPE = BLOCKS.registerBlock(
            "saddle_pipe", SaddlePipeBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SADDLE_PIPE_ITEM = ITEMS.registerSimpleBlockItem(SADDLE_PIPE);
    public static final DeferredBlock<ShuttleValveBlock> SHUTTLE_VALVE = BLOCKS.registerBlock(
            "shuttle_valve", ShuttleValveBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHUTTLE_VALVE_ITEM = ITEMS.registerSimpleBlockItem(SHUTTLE_VALVE);
    public static final DeferredBlock<FloatSwitchBlock> FLOAT_SWITCH = BLOCKS.registerBlock(
            "float_switch", FloatSwitchBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLOAT_SWITCH_ITEM = ITEMS.registerSimpleBlockItem(FLOAT_SWITCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FloatSwitch>> FLOAT_CONTACT =
            ENTITIES.register("float_switch", () -> new BlockEntityType<>(FloatSwitch::new, FLOAT_SWITCH.get()));
    public static final DeferredBlock<MakeupValveBlock> MAKEUP_VALVE = BLOCKS.registerBlock(
            "makeup_valve", MakeupValveBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MAKEUP_VALVE_ITEM = ITEMS.registerSimpleBlockItem(MAKEUP_VALVE);
    public static final DeferredBlock<EqualizingValveBlock> EQUALIZING_VALVE = BLOCKS.registerBlock(
            "equalizing_valve", EqualizingValveBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> EQUALIZING_VALVE_ITEM = ITEMS.registerSimpleBlockItem(EQUALIZING_VALVE);
    public static final DeferredBlock<DoseMeterBlock> DOSE_METER = BLOCKS.registerBlock(
            "dose_meter", DoseMeterBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DOSE_METER_ITEM = ITEMS.registerSimpleBlockItem(DOSE_METER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DoseMeter>> DOSE_REGISTER =
            ENTITIES.register("dose_meter", () -> new BlockEntityType<>(DoseMeter::new, DOSE_METER.get()));
    public static final DeferredBlock<RainCrownBlock> RAIN_CROWN = BLOCKS.registerBlock(
            "rain_crown", RainCrownBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RAIN_CROWN_ITEM = ITEMS.registerSimpleBlockItem(RAIN_CROWN);
    public static final DeferredBlock<RainTroughBlock> RAIN_TROUGH = BLOCKS.registerBlock(
            "rain_trough", RainTroughBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RAIN_TROUGH_ITEM = ITEMS.registerSimpleBlockItem(RAIN_TROUGH);
    public static final DeferredBlock<CisternBlock> CISTERN = BLOCKS.registerBlock(
            "cistern", CisternBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CISTERN_ITEM = ITEMS.registerSimpleBlockItem(CISTERN);
    public static final DeferredBlock<CisternValveBlock> CISTERN_VALVE = BLOCKS.registerBlock(
            "cistern_valve", CisternValveBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CISTERN_VALVE_ITEM = ITEMS.registerSimpleBlockItem(CISTERN_VALVE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.AqueductBlock> AQUEDUCT=BLOCKS.registerBlock("aqueduct",io.github.tki_sor.veilmatics.server.AqueductBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AQUEDUCT_ITEM=ITEMS.registerSimpleBlockItem(AQUEDUCT);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.AqueductBlock.Pier> AQUEDUCT_PIER=BLOCKS.registerBlock("aqueduct_pier",io.github.tki_sor.veilmatics.server.AqueductBlock.Pier::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AQUEDUCT_PIER_ITEM=ITEMS.registerSimpleBlockItem(AQUEDUCT_PIER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.AqueductBlock.Divider> AQUEDUCT_WEIR=BLOCKS.registerBlock("aqueduct_weir",io.github.tki_sor.veilmatics.server.AqueductBlock.Divider::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> AQUEDUCT_WEIR_ITEM=ITEMS.registerSimpleBlockItem(AQUEDUCT_WEIR);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Scale> LOCK_WEIGHBRIDGE=BLOCKS.registerBlock("lock_weighbridge",io.github.tki_sor.veilmatics.server.CanalLift.Scale::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOCK_WEIGHBRIDGE_ITEM=ITEMS.registerSimpleBlockItem(LOCK_WEIGHBRIDGE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Backhaul> LOCK_RETURN_DOCK=BLOCKS.registerBlock("lock_return_dock",io.github.tki_sor.veilmatics.server.CanalLift.Backhaul::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOCK_RETURN_DOCK_ITEM=ITEMS.registerSimpleBlockItem(LOCK_RETURN_DOCK);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Core> CANAL_LIFT=BLOCKS.registerBlock("canal_lift",io.github.tki_sor.veilmatics.server.CanalLift.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CANAL_LIFT_ITEM=ITEMS.registerSimpleBlockItem(CANAL_LIFT);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Guide> LOCK_GUIDE=BLOCKS.registerBlock("lock_guide",io.github.tki_sor.veilmatics.server.CanalLift.Guide::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOCK_GUIDE_ITEM=ITEMS.registerSimpleBlockItem(LOCK_GUIDE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Landing> LOCK_LANDING=BLOCKS.registerBlock("lock_landing",io.github.tki_sor.veilmatics.server.CanalLift.Landing::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOCK_LANDING_ITEM=ITEMS.registerSimpleBlockItem(LOCK_LANDING);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanalLift.Sluice> LOCK_SLUICE=BLOCKS.registerBlock("lock_sluice",io.github.tki_sor.veilmatics.server.CanalLift.Sluice::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LOCK_SLUICE_ITEM=ITEMS.registerSimpleBlockItem(LOCK_SLUICE);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.CanalLockEntity>> CANAL_LIFT_BODY=ENTITIES.register("canal_lift_body",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.CanalLockEntity::new,CANAL_LIFT.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.AqueductCell>> AQUEDUCT_CELL=ENTITIES.register("aqueduct_cell",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.AqueductCell::new,AQUEDUCT.get()));
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.KelpFarm.Winch> KELP_CAPSTAN=BLOCKS.registerBlock("kelp_capstan",io.github.tki_sor.veilmatics.server.KelpFarm.Winch::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KELP_CAPSTAN_ITEM=ITEMS.registerSimpleBlockItem(KELP_CAPSTAN);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.KelpFarm.Float> CULTURE_FLOAT=BLOCKS.registerBlock("culture_float",io.github.tki_sor.veilmatics.server.KelpFarm.Float::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CULTURE_FLOAT_ITEM=ITEMS.registerSimpleBlockItem(CULTURE_FLOAT);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.KelpFarm.Line> KELP_DROPPER=BLOCKS.registerBlock("kelp_dropper",io.github.tki_sor.veilmatics.server.KelpFarm.Line::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> KELP_DROPPER_ITEM=ITEMS.registerSimpleBlockItem(KELP_DROPPER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.KelpFarm.Inlet> MARICULTURE_INLET=BLOCKS.registerBlock("mariculture_inlet",io.github.tki_sor.veilmatics.server.KelpFarm.Inlet::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> MARICULTURE_INLET_ITEM=ITEMS.registerSimpleBlockItem(MARICULTURE_INLET);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.KelpYard>> KELP_YARD_ENTITY=ENTITIES.register("kelp_farm",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.KelpYard::new,KELP_CAPSTAN.get()));
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ReedTerrace.Core> TERRACE_HEADGATE=BLOCKS.registerBlock("terrace_headgate",io.github.tki_sor.veilmatics.server.ReedTerrace.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TERRACE_HEADGATE_ITEM=ITEMS.registerSimpleBlockItem(TERRACE_HEADGATE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ReedTerrace.Gate> TERRACE_INLET=BLOCKS.registerBlock("terrace_inlet",io.github.tki_sor.veilmatics.server.ReedTerrace.Gate::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> TERRACE_INLET_ITEM=ITEMS.registerSimpleBlockItem(TERRACE_INLET);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ReedTerrace.Bed> REED_TERRACE=BLOCKS.registerBlock("reed_terrace",io.github.tki_sor.veilmatics.server.ReedTerrace.Bed::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> REED_TERRACE_ITEM=ITEMS.registerSimpleBlockItem(REED_TERRACE);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ReedTerrace.Reel> CANE_REEL=BLOCKS.registerBlock("cane_reel",io.github.tki_sor.veilmatics.server.ReedTerrace.Reel::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CANE_REEL_ITEM=ITEMS.registerSimpleBlockItem(CANE_REEL);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.CanePlanter> CANE_PLANTER=BLOCKS.registerBlock("cane_planter",io.github.tki_sor.veilmatics.server.CanePlanter::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CANE_PLANTER_ITEM=ITEMS.registerSimpleBlockItem(CANE_PLANTER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.NurseryRoof.Pane> NURSERY_GLAZING=BLOCKS.registerBlock("nursery_glazing",io.github.tki_sor.veilmatics.server.NurseryRoof.Pane::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> NURSERY_GLAZING_ITEM=ITEMS.registerSimpleBlockItem(NURSERY_GLAZING);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.NurseryRoof.Lamp> NURSERY_LAMP=BLOCKS.registerBlock("nursery_lamp",io.github.tki_sor.veilmatics.server.NurseryRoof.Lamp::new,p->machine(p).noOcclusion().lightLevel(s->s.getValue(io.github.tki_sor.veilmatics.server.NurseryRoof.LIT)?7:0));
    public static final DeferredItem<BlockItem> NURSERY_LAMP_ITEM=ITEMS.registerSimpleBlockItem(NURSERY_LAMP);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.NurseryRoof.Gutter> CONDENSATE_GUTTER=BLOCKS.registerBlock("condensate_gutter",io.github.tki_sor.veilmatics.server.NurseryRoof.Gutter::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONDENSATE_GUTTER_ITEM=ITEMS.registerSimpleBlockItem(CONDENSATE_GUTTER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.ReedField>> REED_FIELD_ENTITY=ENTITIES.register("reed_field",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.ReedField::new,TERRACE_HEADGATE.get()));

    public static final DeferredBlock<EtchingPart.Head> ETCHING_HALL=BLOCKS.registerBlock("etching_hall",EtchingPart.Head::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.GantryRail> ETCHING_GANTRY_RAIL=BLOCKS.registerBlock(
            "etch_gantry_rail",EtchingPart.GantryRail::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_GANTRY_RAIL_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_GANTRY_RAIL);
    public static final DeferredBlock<EtchingPart.Bath> ETCHING_BATH=BLOCKS.registerBlock("etching_bath",EtchingPart.Bath::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Electrode> ETCHING_ELECTRODE=BLOCKS.registerBlock("etching_electrode",EtchingPart.Electrode::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Port> ETCHING_STOCK=BLOCKS.registerBlock("etching_stock",p->new EtchingPart.Port(p,EtchingPart.STOCK),p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Port> ETCHING_CRYSTAL=BLOCKS.registerBlock("etching_crystal",p->new EtchingPart.Port(p,EtchingPart.CRYSTAL),p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Port> ETCHING_GRAINS=BLOCKS.registerBlock("etching_grains",p->new EtchingPart.Port(p,EtchingPart.GRAINS),p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Settler> ETCHING_SETTLER=BLOCKS.registerBlock(
            "etching_settler",EtchingPart.Settler::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.EtchManifoldBlock> ETCHING_MANIFOLD=BLOCKS.registerBlock("etching_manifold",io.github.tki_sor.veilmatics.server.EtchManifoldBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_MANIFOLD_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_MANIFOLD);
    public static final DeferredItem<BlockItem> ETCHING_SETTLER_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_SETTLER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.EtchSettlingTank>> ETCH_SETTLING_TANK=
            ENTITIES.register("etch_settling_tank",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.EtchSettlingTank::new,ETCHING_SETTLER.get()));
    public static final DeferredBlock<EtchingPart.Port> ETCHING_RINSE=BLOCKS.registerBlock("etching_rinse",p->new EtchingPart.Port(p,EtchingPart.WATER),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_HALL_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_HALL);
    public static final DeferredItem<BlockItem> ETCHING_BATH_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_BATH);
    public static final DeferredItem<BlockItem> ETCHING_ELECTRODE_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_ELECTRODE);
    public static final DeferredItem<BlockItem> ETCHING_STOCK_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_STOCK);
    public static final DeferredItem<BlockItem> ETCHING_CRYSTAL_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_CRYSTAL);
    public static final DeferredItem<BlockItem> ETCHING_GRAINS_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_GRAINS);
    public static final DeferredItem<BlockItem> ETCHING_RINSE_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_RINSE);
    public static final DeferredBlock<EtchingPart.Platen> ETCHING_PLATEN=BLOCKS.registerBlock("etching_platen",EtchingPart.Platen::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.EtchLinkBlock> ETCHING_TRANSFER = BLOCKS.registerBlock(
            "etching_transfer",io.github.tki_sor.veilmatics.server.EtchLinkBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_TRANSFER_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_TRANSFER);
    public static final DeferredBlock<EtchDiverter> ETCHING_DIVERTER=BLOCKS.registerBlock(
            "etching_diverter",EtchDiverter::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_DIVERTER_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_DIVERTER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.EtchLinkStore>> ETCHING_TRANSFER_STOCK =
            ENTITIES.register("etching_transfer_stock",()->new BlockEntityType<>(
                    io.github.tki_sor.veilmatics.server.EtchLinkStore::new,ETCHING_TRANSFER.get(),ETCHING_DIVERTER.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.EtchDryBed>> ETCHING_DRY_WORK =
            ENTITIES.register("etching_dry_work",()->new BlockEntityType<>(
                    io.github.tki_sor.veilmatics.server.EtchDryBed::new,ETCHING_PLATEN.get()));
    public static final DeferredBlock<EtchingPart.Laminator> ETCHING_LAMINATOR=BLOCKS.registerBlock("etching_laminator",EtchingPart.Laminator::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<EtchingPart.Port> ETCHING_BOARD_GATE=BLOCKS.registerBlock("etching_board_gate",
            EtchingPart.BoardGate::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> ETCHING_PLATEN_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_PLATEN);
    public static final DeferredItem<BlockItem> ETCHING_LAMINATOR_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_LAMINATOR);
    public static final DeferredItem<BlockItem> ETCHING_BOARD_GATE_ITEM=ITEMS.registerSimpleBlockItem(ETCHING_BOARD_GATE);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<EtchBoardSpool>> ETCH_BOARD_SPOOL=
            ENTITIES.register("etch_board_spool",()->new BlockEntityType<>(EtchBoardSpool::new,ETCHING_BOARD_GATE.get()));

    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<EtchingGallery>> ETCHING_GALLERY=
            ENTITIES.register("etching_gallery",()->new BlockEntityType<>(EtchingGallery::new,ETCHING_HALL.get()));

    public static final DeferredBlock<BrineWorksBlock.Core> BRINE_WORKS=BLOCKS.registerBlock("brine_works",BrineWorksBlock.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BRINE_WORKS_ITEM=ITEMS.registerSimpleBlockItem(BRINE_WORKS);
    public static final DeferredBlock<BrineWorksBlock.Vat> BRINE_VAT=BLOCKS.registerBlock("brine_vat",BrineWorksBlock.Vat::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BRINE_VAT_ITEM=ITEMS.registerSimpleBlockItem(BRINE_VAT);
    public static final DeferredBlock<BrineWorksBlock.Rack> GROWTH_RACK=BLOCKS.registerBlock("growth_rack",BrineWorksBlock.Rack::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GROWTH_RACK_ITEM=ITEMS.registerSimpleBlockItem(GROWTH_RACK);
    public static final DeferredBlock<BrineWorksBlock.Port> BRINE_HEADER=BLOCKS.registerBlock("brine_header",BrineWorksBlock.Port::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> BRINE_HEADER_ITEM=ITEMS.registerSimpleBlockItem(BRINE_HEADER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<BrineWorksEntity>> BRINE_WORKS_DATA=ENTITIES.register("brine_works_data",()->new BlockEntityType<>(BrineWorksEntity::new,BRINE_WORKS.get()));
    public static final DeferredBlock<CoastalStillBlock.Core> COASTAL_STILL=BLOCKS.registerBlock("coastal_still",CoastalStillBlock.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> COASTAL_STILL_ITEM=ITEMS.registerSimpleBlockItem(COASTAL_STILL);
    public static final DeferredBlock<CoastalStillBlock.Vessel> FLASH_VESSEL=BLOCKS.registerBlock("flash_vessel",CoastalStillBlock.Vessel::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> FLASH_VESSEL_ITEM=ITEMS.registerSimpleBlockItem(FLASH_VESSEL);
    public static final DeferredBlock<CoastalStillBlock.Bundle> DISTILLER_BUNDLE=BLOCKS.registerBlock("distiller_bundle",CoastalStillBlock.Bundle::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DISTILLER_BUNDLE_ITEM=ITEMS.registerSimpleBlockItem(DISTILLER_BUNDLE);
    public static final DeferredBlock<CoastalStillBlock.Port> DESAL_PORT=BLOCKS.registerBlock("desal_port",CoastalStillBlock.Port::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DESAL_PORT_ITEM=ITEMS.registerSimpleBlockItem(DESAL_PORT);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<DistillationBody>> DISTILLATION_BODY=ENTITIES.register("distillation_body",()->new BlockEntityType<>(DistillationBody::new,COASTAL_STILL.get()));
    public static final DeferredBlock<GlassworksBlock.Core> GLASSWORKS_CORE=BLOCKS.registerBlock("glassworks_core",GlassworksBlock.Core::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GLASSWORKS_CORE_ITEM=ITEMS.registerSimpleBlockItem(GLASSWORKS_CORE);
    public static final DeferredBlock<GlassworksBlock.Bath> GLASSWORKS_BATH=BLOCKS.registerBlock("glassworks_bath",GlassworksBlock.Bath::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GLASSWORKS_BATH_ITEM=ITEMS.registerSimpleBlockItem(GLASSWORKS_BATH);
    public static final DeferredBlock<GlassworksBlock.Electrode> GLASSWORKS_ELECTRODE=BLOCKS.registerBlock("glassworks_electrode",GlassworksBlock.Electrode::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GLASSWORKS_ELECTRODE_ITEM=ITEMS.registerSimpleBlockItem(GLASSWORKS_ELECTRODE);
    public static final DeferredBlock<GlassworksBlock.Mouth> GLASSWORKS_MOUTH=BLOCKS.registerBlock("glassworks_mouth",GlassworksBlock.Mouth::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> GLASSWORKS_MOUTH_ITEM=ITEMS.registerSimpleBlockItem(GLASSWORKS_MOUTH);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<GlassworksEntity>> GLASSWORKS_STORE=ENTITIES.register("glassworks_store",()->new BlockEntityType<>(GlassworksEntity::new,GLASSWORKS_CORE.get()));
    public static final DeferredBlock<WarehouseBlock.Controller> WAREHOUSE_CONTROLLER = BLOCKS.registerBlock(
            "warehouse_controller", WarehouseBlock.Controller::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAREHOUSE_CONTROLLER_ITEM = ITEMS.registerSimpleBlockItem(WAREHOUSE_CONTROLLER);
    public static final DeferredBlock<WarehouseBlock.Bay> WAREHOUSE_BAY = BLOCKS.registerBlock(
            "warehouse_bay", WarehouseBlock.Bay::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAREHOUSE_BAY_ITEM = ITEMS.registerSimpleBlockItem(WAREHOUSE_BAY);
    public static final DeferredBlock<WarehouseBlock.Port> WAREHOUSE_PORT = BLOCKS.registerBlock(
            "warehouse_port", WarehouseBlock.Port::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAREHOUSE_PORT_ITEM = ITEMS.registerSimpleBlockItem(WAREHOUSE_PORT);
    public static final DeferredBlock<WarehouseBlock> WAREHOUSE_SHUTTLE = BLOCKS.registerBlock(
            "warehouse_shuttle", p -> new WarehouseBlock(p,"shuttle",false), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAREHOUSE_SHUTTLE_ITEM = ITEMS.registerSimpleBlockItem(WAREHOUSE_SHUTTLE);
    public static final DeferredBlock<WarehouseBlock.Track> WAREHOUSE_TRACK = BLOCKS.registerBlock(
            "warehouse_track", WarehouseBlock.Track::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WAREHOUSE_TRACK_ITEM = ITEMS.registerSimpleBlockItem(WAREHOUSE_TRACK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WarehouseStock>> WAREHOUSE_STOCK =
            ENTITIES.register("warehouse_stock", () -> new BlockEntityType<>(WarehouseStock::new,WAREHOUSE_BAY.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WarehouseGate>> WAREHOUSE_GATE =
            ENTITIES.register("warehouse_gate", () -> new BlockEntityType<>(WarehouseGate::new,WAREHOUSE_PORT.get()));

    public static final DeferredBlock<DamPlant.Gate> RESERVOIR_GATE=BLOCKS.registerBlock("reservoir_gate",DamPlant.Gate::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RESERVOIR_GATE_ITEM=ITEMS.registerSimpleBlockItem(RESERVOIR_GATE);
    public static final DeferredBlock<DamPlant> DAM_WALL=BLOCKS.registerBlock("dam_wall",p->new DamPlant(p,"dam_wall"),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DAM_WALL_ITEM=ITEMS.registerSimpleBlockItem(DAM_WALL);
    public static final DeferredBlock<DamPlant> DAM_CREST=BLOCKS.registerBlock("dam_crest",p->new DamPlant(p,"dam_crest"),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DAM_CREST_ITEM=ITEMS.registerSimpleBlockItem(DAM_CREST);
    public static final DeferredBlock<DamPlant.Intake> DAM_INTAKE=BLOCKS.registerBlock("dam_intake",DamPlant.Intake::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DAM_INTAKE_ITEM=ITEMS.registerSimpleBlockItem(DAM_INTAKE);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<ReservoirEntity>> RESERVOIR_BODY=ENTITIES.register("reservoir_body",()->new BlockEntityType<>(ReservoirEntity::new,RESERVOIR_GATE.get()));
    public static final DeferredBlock<WellGalleryBlock> WELL_HEAD=BLOCKS.registerBlock("well_head",WellGalleryBlock::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WELL_HEAD_ITEM=ITEMS.registerSimpleBlockItem(WELL_HEAD);
    public static final DeferredBlock<WellGalleryBlock> WELL_RECHARGE=BLOCKS.registerBlock("well_recharge",p->new WellGalleryBlock(p,true),p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WELL_RECHARGE_ITEM=ITEMS.registerSimpleBlockItem(WELL_RECHARGE);
    public static final DeferredBlock<VoxelPlantBlock> WELL_SCREEN=BLOCKS.registerBlock("well_screen",WellGalleryBlock::screen,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WELL_SCREEN_ITEM=ITEMS.registerSimpleBlockItem(WELL_SCREEN);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<WellGalleryEntity>> WELL_SUMP=ENTITIES.register("well_sump",()->new BlockEntityType<>(WellGalleryEntity::new,WELL_HEAD.get(),WELL_RECHARGE.get()));
    public static final DeferredBlock<WaterworksBlock.Core> WATERWORKS_CORE = BLOCKS.registerBlock(
            "waterworks_core", WaterworksBlock.Core::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> WATERWORKS_CORE_ITEM = ITEMS.registerSimpleBlockItem(WATERWORKS_CORE);
    public static final DeferredBlock<WaterworksBlock> VESSEL_CHAMBER = BLOCKS.registerBlock(
            "vessel_chamber", p -> new WaterworksBlock(p,"chamber",false), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> VESSEL_CHAMBER_ITEM = ITEMS.registerSimpleBlockItem(VESSEL_CHAMBER);
    public static final DeferredBlock<WaterworksBlock.Glass> VESSEL_GLASS = BLOCKS.registerBlock(
            "vessel_glass", WaterworksBlock.Glass::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> VESSEL_GLASS_ITEM = ITEMS.registerSimpleBlockItem(VESSEL_GLASS);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.DewParts.Chiller> DEW_CHILLER=BLOCKS.registerBlock("dew_chiller",io.github.tki_sor.veilmatics.server.DewParts.Chiller::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DEW_CHILLER_ITEM=ITEMS.registerSimpleBlockItem(DEW_CHILLER);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.DewParts.Coil> DEW_COIL=BLOCKS.registerBlock("dew_coil",io.github.tki_sor.veilmatics.server.DewParts.Coil::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> DEW_COIL_ITEM=ITEMS.registerSimpleBlockItem(DEW_COIL);
    public static final DeferredBlock<io.github.tki_sor.veilmatics.server.ShoreIntake> SHORE_INTAKE = BLOCKS.registerBlock("shore_intake",io.github.tki_sor.veilmatics.server.ShoreIntake::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SHORE_INTAKE_ITEM=ITEMS.registerSimpleBlockItem(SHORE_INTAKE);
    public static final DeferredBlock<WaterworksBlock.Impeller> VESSEL_IMPELLER = BLOCKS.registerBlock(
            "vessel_impeller", WaterworksBlock.Impeller::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> VESSEL_IMPELLER_ITEM = ITEMS.registerSimpleBlockItem(VESSEL_IMPELLER);
    public static final DeferredBlock<WaterworksBlock.Port> VESSEL_PORT = BLOCKS.registerBlock(
            "vessel_port", WaterworksBlock.Port::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> VESSEL_PORT_ITEM = ITEMS.registerSimpleBlockItem(VESSEL_PORT);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WaterworksEntity>> WATERWORKS_STORE =
            ENTITIES.register("waterworks_store", () -> new BlockEntityType<>(WaterworksEntity::new,WATERWORKS_CORE.get()));
    public static final DeferredBlock<SteamCondenserBlock.Core> CONDENSER_CORE = BLOCKS.registerBlock(
            "steam_condenser", SteamCondenserBlock.Core::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONDENSER_CORE_ITEM = ITEMS.registerSimpleBlockItem(CONDENSER_CORE);
    public static final DeferredBlock<SteamCondenserBlock.Receiver> CONDENSER_RECEIVER = BLOCKS.registerBlock(
            "condenser_receiver", SteamCondenserBlock.Receiver::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONDENSER_RECEIVER_ITEM = ITEMS.registerSimpleBlockItem(CONDENSER_RECEIVER);
    public static final DeferredBlock<SteamCondenserBlock.Radiator> CONDENSER_FINS = BLOCKS.registerBlock(
            "condenser_fins", SteamCondenserBlock.Radiator::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONDENSER_FINS_ITEM = ITEMS.registerSimpleBlockItem(CONDENSER_FINS);
    public static final DeferredBlock<SteamCondenserBlock.Drain> CONDENSER_DRAIN = BLOCKS.registerBlock(
            "condenser_drain", SteamCondenserBlock.Drain::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> CONDENSER_DRAIN_ITEM = ITEMS.registerSimpleBlockItem(CONDENSER_DRAIN);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CondenserBody>> CONDENSER_BODY =
            ENTITIES.register("condenser_body", () -> new BlockEntityType<>(CondenserBody::new,CONDENSER_CORE.get()));
    public static final DeferredBlock<SteamReservoirBlock.Core> STEAM_RESERVOIR = BLOCKS.registerBlock(
            "steam_reservoir", SteamReservoirBlock.Core::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_RESERVOIR_ITEM = ITEMS.registerSimpleBlockItem(STEAM_RESERVOIR);
    public static final DeferredBlock<SteamReservoirBlock.Pod> STEAM_VESSEL = BLOCKS.registerBlock(
            "steam_vessel", SteamReservoirBlock.Pod::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_VESSEL_ITEM = ITEMS.registerSimpleBlockItem(STEAM_VESSEL);
    public static final DeferredBlock<SteamReservoirBlock.Port> STEAM_RECEIVER = BLOCKS.registerBlock(
            "steam_receiver", p -> new SteamReservoirBlock.Port(p,true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_RECEIVER_ITEM = ITEMS.registerSimpleBlockItem(STEAM_RECEIVER);
    public static final DeferredBlock<SteamReservoirBlock.Port> STEAM_HEADER = BLOCKS.registerBlock(
            "steam_header", p -> new SteamReservoirBlock.Port(p,false), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> STEAM_HEADER_ITEM = ITEMS.registerSimpleBlockItem(STEAM_HEADER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SteamGallery>> STEAM_GALLERY =
            ENTITIES.register("steam_gallery", () -> new BlockEntityType<>(SteamGallery::new,
                    STEAM_RESERVOIR.get(),STEAM_VESSEL.get()));
    public static final DeferredBlock<LunariumPart.Core> LUNARIUM = BLOCKS.registerBlock(
            "lunarium", LunariumPart.Core::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNARIUM_ITEM = ITEMS.registerSimpleBlockItem(LUNARIUM);
    public static final DeferredBlock<LunarHeatReceiverBlock> LUNAR_HEAT_RECEIVER = BLOCKS.registerBlock(
            "lunar_heat_receiver",LunarHeatReceiverBlock::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_HEAT_RECEIVER_ITEM=ITEMS.registerSimpleBlockItem(LUNAR_HEAT_RECEIVER);
    public static final DeferredBlock<LunarGridTapBlock> LUNAR_GRID_TAP = BLOCKS.registerBlock(
            "lunar_grid_tap",LunarGridTapBlock::new,p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_GRID_TAP_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_GRID_TAP);
    public static final DeferredBlock<LunarSpring> SPRING_LENS = BLOCKS.registerBlock("spring_lens", LunarSpring::new, p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPRING_LENS_ITEM = ITEMS.registerSimpleBlockItem(SPRING_LENS);
    public static final DeferredBlock<LunarSpring.Bowl> SPRING_BOWL = BLOCKS.registerBlock("spring_bowl", LunarSpring.Bowl::new, p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SPRING_BOWL_ITEM = ITEMS.registerSimpleBlockItem(SPRING_BOWL);
    public static final DeferredBlock<ResonantEtchBlock.Bed> RESONANT_ENGRAVER = BLOCKS.registerBlock(
            "resonant_engraver",ResonantEtchBlock.Bed::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<ResonantEtchBlock.Pole> RESONANT_EMITTER = BLOCKS.registerBlock(
            "resonant_emitter",ResonantEtchBlock.Pole::new,p->machine(p).noOcclusion());
    public static final DeferredBlock<ResonantEtchBlock.Relay> RESONANT_RELAY = BLOCKS.registerBlock(
            "resonant_relay",ResonantEtchBlock.Relay::new,p->machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RESONANT_RELAY_ITEM=ITEMS.registerSimpleBlockItem(RESONANT_RELAY);
    public static final DeferredItem<BlockItem> RESONANT_ENGRAVER_ITEM=ITEMS.registerSimpleBlockItem(RESONANT_ENGRAVER);
    public static final DeferredItem<BlockItem> RESONANT_EMITTER_ITEM=ITEMS.registerSimpleBlockItem(RESONANT_EMITTER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<ResonantEtchWork>> RESONANT_ETCH_WORK =
            ENTITIES.register("resonant_etch_work",()->new BlockEntityType<>(ResonantEtchWork::new,RESONANT_ENGRAVER.get()));
    public static final DeferredBlock<LunarTemperBlock> LUNAR_TEMPER = BLOCKS.registerBlock(
            "lunar_temper", LunarTemperBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_TEMPER_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_TEMPER);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<LunarTemperWork>> LUNAR_TEMPER_WORK =
            ENTITIES.register("lunar_temper_work",()->new BlockEntityType<>(LunarTemperWork::new,LUNAR_TEMPER.get()));
    public static final DeferredBlock<LunariumPart.Bank> LUNAR_BANK = BLOCKS.registerBlock(
            "lunar_bank", LunariumPart.Bank::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_BANK_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_BANK);
    public static final DeferredBlock<LunariumPart.Aperture> LUNAR_APERTURE = BLOCKS.registerBlock(
            "lunar_aperture", LunariumPart.Aperture::new, p -> machine(p).noOcclusion());
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<io.github.tki_sor.veilmatics.server.MoonCrownBearing>> MOON_CROWN_BEARING =
            ENTITIES.register("moon_crown_bearing",()->new BlockEntityType<>(io.github.tki_sor.veilmatics.server.MoonCrownBearing::new,LUNAR_APERTURE.get()));
    public static final DeferredItem<BlockItem> LUNAR_APERTURE_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_APERTURE);
    public static final DeferredBlock<LunariumPart.Socket> LUNAR_FEED = BLOCKS.registerBlock(
            "lunar_feed", p -> new LunariumPart.Socket(p,true), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_FEED_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_FEED);
    public static final DeferredBlock<LunariumPart.Socket> LUNAR_DISCHARGE = BLOCKS.registerBlock(
            "lunar_discharge", p -> new LunariumPart.Socket(p,false), p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> LUNAR_DISCHARGE_ITEM = ITEMS.registerSimpleBlockItem(LUNAR_DISCHARGE);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<SawTrolley>> SAW_TROLLEY_ENTITY=ENTITIES.register("saw_trolley",()->new BlockEntityType<>(SawTrolley::new,TRAVELLING_SAW.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<DressingDrive>> DRESSING_DRIVE_ENTITY=ENTITIES.register("dressing_drive",()->new BlockEntityType<>(DressingDrive::new,DRESSING_MOTOR.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<DressingTable>> DRESSING_TABLE_ENTITY=ENTITIES.register("dressing_table",()->new BlockEntityType<>(DressingTable::new,DRESSING_BED.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Stockyard.Ledger>> STOCKYARD_LEDGER=ENTITIES.register("stockyard_ledger",()->new BlockEntityType<>(Stockyard.Ledger::new,AGGREGATE_STACKER.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<QuarryLedger>> QUARRY_DRIVE_ENTITY=ENTITIES.register("quarry_drive",()->new BlockEntityType<>(QuarryLedger::new,WIRE_SAW_DRIVE.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<QuarrySheave>> QUARRY_WHEEL_ENTITY=ENTITIES.register("quarry_wheel",()->new BlockEntityType<>(QuarrySheave::new,QUARRY_SHEAVE.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LunariumStore>> LUNARIUM_STORE =
            ENTITIES.register("lunarium_store", () -> new BlockEntityType<>(LunariumStore::new,LUNARIUM.get()));
    public static final DeferredBlock<RiserGlassBlock> RISER_GLASS = BLOCKS.registerBlock(
            "riser_glass", RiserGlassBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> RISER_GLASS_ITEM = ITEMS.registerSimpleBlockItem(RISER_GLASS);
    public static final DeferredBlock<SurgeTankBlock> SURGE_TANK = BLOCKS.registerBlock(
            "surge_tank", SurgeTankBlock::new, p -> machine(p).noOcclusion());
    public static final DeferredItem<BlockItem> SURGE_TANK_ITEM = ITEMS.registerSimpleBlockItem(SURGE_TANK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ProcessBuffer>> PROCESS_BUFFER =
            ENTITIES.register("process_buffer", () -> new BlockEntityType<>(ProcessBuffer::new,
                    WASH_HEADWORKS.get(), GRAVITY_SCREEN.get(), MAGNETIC_DRUM.get(), GLASSWORKS_MOUTH.get(), ETCHING_ELECTRODE.get(), ETCHING_LAMINATOR.get(), BRINE_HEADER.get(), STEAM_GENERATOR.get(), ELECTROLYSIS_CELL.get(), ARCANE_ASSEMBLER.get(), ALLOY_FURNACE.get(), SUNWELL.get(),
                    QUARRY_WATER_BOX.get(), CALCINING_FIREBOX.get(), KILN_DRAW_ARCH.get(), KILN_CHARGE_BELL.get(), KILN_DRYING_RACK.get(), CLAY_WASHER.get(), FILTER_PLATEN.get(), GEOTHERMAL_WELLHEAD.get(), GANGUE_SCREEN.get(), SEISMIC_RECORDER.get(), PIT_WINDER.get(), SHAFT_COLLAR.get(), CHARCOAL_KILN.get(), INDUCTION_HEARTH.get(), HEARTH_WINDING.get(), CHARGE_REGENERATOR.get(), CHARGE_HATCH.get(), CASTING_TAP.get(), BLAST_FOUNDRY.get(), HYDRO_HOIST.get(), ORE_CRUSHER.get(), CRUSHER_ROLL.get(), MAGNETIC_SEPARATOR.get(), RIFFLE_TABLE.get(), SWAGE_MILL.get(), WIRE_MILL.get(), IMPULSE_TURBINE.get(), EXHAUST_TURBINE.get(), STEAM_DRUM.get(), STEAM_ENGINE.get(), ROCK_CONDENSER.get(), THERMOPILE.get(), LAVA_LADLE.get(),
                    OPTICAL_POLISHER.get(), OPTICAL_SPINDLE.get(), TIMBER_MILL.get(), CRYSTAL_PAN.get(), BUCKET_DOCK.get(), GEAR_LATHE.get(), PRECISION_WORKS.get(), WORKHOLDING_BED.get(), ROTARY_FIXTURE.get(), PIPE_VISE.get(), TRAVERSE_WAY.get(), TRAVERSE_INDEX.get(), SPINDLE_TURNOUT.get(), PORTAL_HEADSTOCK.get(), MACHINING_DRIVE.get(), MACHINING_PORT.get(), SALVAGE_BENCH.get(), TURNING_HEADSTOCK.get(), CONTINUOUS_CASTER.get(), GLASS_KILN.get(), ANNEALING_ROLL.get(), CRYSTAL_RETORT.get(), PLATING_BATH.get(), COPPICE_MILL.get(),
                    LUNAR_FEED.get(), LUNAR_DISCHARGE.get(), SURGE_TANK.get(), RISER_GLASS.get(), CISTERN.get(), MOON_INFUSER.get()));

    private static Properties machine(Properties properties) {
        return properties.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE);
    }

    private ContentRegistry() {}

    public static void register(IEventBus modBus) {
        DeferredRegister<MapCodec<? extends ChunkGenerator>> generators =
                DeferredRegister.create(Registries.CHUNK_GENERATOR, Veilmatics.MOD_ID);
        generators.register("industrial", () -> IndustrialGenerator.CODEC);
        generators.register("valley", () -> ValleyGenerator.CODEC);
        generators.register(modBus);
        DeferredRegister<MapCodec<? extends BiomeSource>> sources =
                DeferredRegister.create(Registries.BIOME_SOURCE, Veilmatics.MOD_ID);
        sources.register("industrial", () -> IndustrialGenerator.Regions.CODEC);
        sources.register(modBus);

        FactoryCatalog.register(TABS);

        modBus.addListener(WorksCrateBlock::registerBarrel);
        BLOCKS.register(modBus);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        VEHICLES.register(modBus);
        modBus.addListener(ProcessBuffer::capabilities);
        TABS.register(modBus);
    }
}

package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationQuote;
import net.minecraftforge.network.NetworkEvent;

/**
 * Server → client: the firm certification quote (design doc §5.2, §18). The
 * client displays it as the official quote; the quoteId must be echoed back on
 * start so the definition cannot be swapped.
 */
@SerialClass
public class CertificationQuoteToClient extends SerialPacketBase {
	@SerialClass.SerialField public String spellId = "";
	@SerialClass.SerialField public long requestId;
	@SerialClass.SerialField public net.minecraft.nbt.CompoundTag details = new net.minecraft.nbt.CompoundTag();
	@SerialClass.SerialField public net.minecraft.nbt.CompoundTag payments = new net.minecraft.nbt.CompoundTag();
	@SerialClass.SerialField public double refundRatio;


	@SerialClass.SerialField
	public String quoteId = "";
	@SerialClass.SerialField
	public String definitionHash = "";
	@SerialClass.SerialField
	public int durationTicks = 0;
	@SerialClass.SerialField
	public double arenaHalfSize = 0;
	@SerialClass.SerialField
	public long startCostUnits = 0;
	@SerialClass.SerialField
	public long issueCostUnits = 0;
	@SerialClass.SerialField
	public long castCostUnits = 0;
	@SerialClass.SerialField
	public long nodeCostUnits = 0;
	@SerialClass.SerialField
	public long totalSpawnUpperBound = 0;
	@SerialClass.SerialField
	public long projectileTicks = 0;
	@SerialClass.SerialField
	public int maxSpawnPerTick = 0;
	@SerialClass.SerialField
	public int peakAliveUpperBound = 0;
	@SerialClass.SerialField
	public long hookExecutionUpperBound = 0;
	@SerialClass.SerialField
	public int rewardDurationTicks = 0;
	@SerialClass.SerialField
	public int spellHp = 0;
	@SerialClass.SerialField
	public int specialNodeQuota = 0;
	@SerialClass.SerialField
	public int ordinaryNodes = 0;
	@SerialClass.SerialField
	public int freeNodeCount = 0;
	@SerialClass.SerialField
	public int experimentalNodes = 0;
	@SerialClass.SerialField
	public int operatorOnlyNodes = 0;
	@SerialClass.SerialField
	public int maxSpawnBudget = 0;
	@SerialClass.SerialField
	public int maxPeakBudget = 0;
	@SerialClass.SerialField
	public long maxProjectileTicksBudget = 0;
	@SerialClass.SerialField
	public long maxHookExecutionsBudget = 0;
	public String capabilities = "";

	public CertificationQuoteToClient() {
	}

	public CertificationQuoteToClient(CertificationQuote quote) {
		this.quoteId = quote.quoteId();
		this.definitionHash = quote.definitionHash();
		this.durationTicks = quote.durationTicks();
		this.arenaHalfSize = quote.arenaHalfSize();
		this.startCostUnits = quote.startCostUnits();
		this.issueCostUnits = quote.issueCostUnits();
		this.castCostUnits = quote.castCostUnits();
		this.nodeCostUnits = quote.draftBudget().nodeCostUnits(quote.nodeSummary());
		this.totalSpawnUpperBound = quote.analysis().totalSpawnUpperBound();
		this.projectileTicks = quote.analysis().projectileTicks();
		this.maxSpawnPerTick = quote.analysis().maxSpawnPerTick();
		this.peakAliveUpperBound = quote.analysis().peakAliveUpperBound();
		this.hookExecutionUpperBound = quote.analysis().hookExecutionUpperBound();
		this.rewardDurationTicks = quote.rewardDurationTicks();
		this.spellHp = quote.spellHp();
		this.specialNodeQuota = quote.specialNodeQuota();
		this.ordinaryNodes = quote.nodeSummary().ordinaryNodes();
		this.freeNodeCount = quote.draftBudget().freeNodeCount();
		this.experimentalNodes = quote.nodeSummary().experimentalNodes();
		this.operatorOnlyNodes = quote.nodeSummary().operatorOnlyNodes();
		var limits = dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisLimits.certification();
		this.maxSpawnBudget = Math.min(quote.maxSpawnPerTickBudget(), limits.maxSpawnPerTick());
		this.maxPeakBudget = Math.min(quote.draftBudget().maxPeakAlive(), limits.maxPeakAlive());
		this.maxProjectileTicksBudget = Math.min(quote.draftBudget().maxProjectileTicks(), limits.maxProjectileTicks());
		this.maxHookExecutionsBudget = Math.min(quote.draftBudget().maxHookExecutions(), limits.maxHookExecutions());
		this.capabilities = quote.analysis().requiredCapabilities().toString();
	}

	public CertificationQuoteToClient(net.minecraft.server.level.ServerPlayer player, String spellId, long requestId,
			CertificationQuote quote, dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftDiagnostics.Report warnings) {
		this(quote);
		this.spellId = spellId;
		this.requestId = requestId;
		this.details = CertificationQuoteErrorToClient.encode(warnings);
		this.refundRatio = dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON.certificationRefundOnFailure.get();
		payment(player, "start", quote.startCostUnits(), dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext.CERTIFICATION_START);
		if (quote.issueCostUnits() > 0) payment(player, "issue", quote.issueCostUnits(), dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext.CERTIFICATION_ISSUE);
		payments.putBoolean("last_spell", quote.healthPlan().rootDefinition().itemForm.cardType()
				== dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType.LAST_SPELL);
		payment(player, "cast_stg", dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost.certifiedUnitsForContext(
				quote.castCostUnits(), quote.healthPlan().rootDefinition().itemForm.cardType(),
				dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext.SPELL_CAST_STG), dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext.SPELL_CAST_STG);
		payment(player, "cast_non_stg", quote.castCostUnits(), dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext.SPELL_CAST_NON_STG);
	}

	private void payment(net.minecraft.server.level.ServerPlayer player, String key, long cost,
			dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext context) {
		var quote = dev.xkmc.youkaishomecoming.content.spell.payment.SpellPaymentRouter.quote(player, cost, context);
		var tag = new net.minecraft.nbt.CompoundTag();
		tag.putString("provider", quote.provider().id().toString());
		tag.putLong("amount", quote.amount());
		tag.putString("description", quote.description());
		payments.put(key, tag);
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> CertificationClientHandler.acceptQuote(this));
		context.setPacketHandled(true);
	}
}

export type InsuranceCategory = 'medical' | 'critical_illness' | 'life' | 'accident';

export interface Product {
  id: number;
  name: string;
  clause_name: string;
  category: InsuranceCategory;
  insurer: string;
  image_url: string | null;
  description: string;
  min_premium: number;
  max_premium: number | null;
  target_group: string;
  highlights: string[];
  status: string;
}

export interface UserSummary {
  id: number;
  username: string;
  email: string;
  displayName: string | null;
  role: 'user' | 'admin';
}

export interface AuthSession {
  access_token: string;
  token_type: 'Bearer';
  expires_in: number;
  user: UserSummary;
}

export interface ChatThread {
  id: string;
  title: string;
  created_at: string;
  updated_at: string;
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
  additionalInfo?: AdditionalInfo[];
  additional_info?: unknown;
}

export interface ChatHistory {
  thread_id: string;
  messages: ChatMessage[];
  interrupt: PlanInterrupt | null;
  additional_info?: unknown;
}

export interface PlanInterrupt {
  plan: unknown;
  confirm_info: string;
  action: Array<'approve' | 'reject'>;
}

export interface ClauseSource {
  source_id: string;
  clause_name?: string | null;
  document_name?: string | null;
  section_path?: string | string[] | null;
  clause_no?: string | null;
  content?: string | null;
  score?: number | null;
  [key: string]: unknown;
}

export interface AdditionalProduct {
  id?: number | string;
  plan_id?: string | null;
  product_id?: number | string;
  name?: string;
  product_name?: string;
  category?: string;
  image_url?: string | null;
  description?: string | null;
  min_premium?: number | string | null;
  annual_premium_budget?: number | string | null;
  target_group?: string | null;
  highlights?: string[];
  recommendation_reason?: string | null;
  reason?: string | null;
  status?: string | null;
  [key: string]: unknown;
}

export interface AdditionalPolicy {
  id?: string;
  policy_number?: string | null;
  application_no?: string | null;
  status?: string | null;
  effective_at?: string | null;
  expires_at?: string | null;
  holder_name?: string | null;
  insured_name?: string | null;
  insured_id_no_masked?: string | null;
  insured_phone?: string | null;
  coverage_amount?: number | string | null;
  premium_amount?: number | string | null;
  payment_frequency?: string | null;
  product_id?: number | string;
  product?: AdditionalProduct;
  coverage_snapshot?: Record<string, unknown> | null;
  policy_snapshot?: Record<string, unknown> | null;
  [key: string]: unknown;
}

export type AdditionalInfo =
  | { type: 'clause_sources'; sources: ClauseSource[] }
  | { type: 'products'; title: string; products: AdditionalProduct[] }
  | { type: 'policies'; title: string; policies: AdditionalPolicy[] };

export interface PricingTemplate {
  schema_version: string;
  schema: {
    fields: Array<{
      key: string;
      label: string;
      type: 'integer' | 'money' | 'plan_select' | 'select';
      required: boolean;
      min?: number;
      max?: number;
      options_ref?: string;
      options?: Array<number | { value: string; label: string }>;
    }>;
    plan_options?: Array<{ value: string; label: string }>;
  };
}

export interface PremiumQuote {
  quote_id: string;
  total_premium: number;
  pricing_mode: string;
  expires_at: string;
  currency: string;
}

export interface CustomerOrder {
  id: string;
  orderNumber: string;
  productName: string | null;
  totalPremium: number;
  status: string;
  createdAt: string;
}

export interface CustomerPolicy {
  id: string;
  policyNumber: string;
  productName: string;
  status: string;
  effectiveAt: string;
  expiresAt: string | null;
  lifetimeCoverage: boolean;
}

export interface CustomerClaim {
  id: string;
  policyId: string | null;
  claimNumber: string | null;
  productName: string | null;
  claimType: string;
  amount: number | null;
  description: string | null;
  status: string;
  submittedAt: string;
  updatedAt: string;
}

export interface PlanOrderLink {
  planId: string;
  itemId: string;
}

export interface InsurancePlan {
  id: string;
  plan_name: string;
  status: 'uninsured' | 'applying' | 'insured';
  summary: string | null;
  items: { id: string; product_id: number; recommendation_reason: string | null; status: 'uninsured' | 'insured' }[];
}
